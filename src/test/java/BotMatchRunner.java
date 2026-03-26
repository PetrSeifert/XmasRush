import com.codingame.gameengine.runner.MultiplayerGameRunner;
import com.codingame.gameengine.runner.dto.AgentDto;
import com.codingame.gameengine.runner.dto.GameResult;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.lang.reflect.Field;

public class BotMatchRunner {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static void main(String[] args) throws Exception {
        MatchConfig config = MatchConfig.fromArgs(args);
        MatchArtifacts artifacts = run(config);
        writeJson(config.normalizedOutput, artifacts.normalizedMatch);
        writeJson(config.rawOutput, artifacts.rawResult);

        System.out.println(String.format(
                Locale.ROOT,
                "seed=%d seat=%s winner=%s score=%d-%d",
                artifacts.normalizedMatch.seed,
                artifacts.normalizedMatch.seat,
                artifacts.normalizedMatch.winner,
                artifacts.normalizedMatch.botA.score,
                artifacts.normalizedMatch.botB.score
        ));
    }

    static MatchArtifacts run(MatchConfig config) {
        System.setProperty("league.level", Integer.toString(config.league));
        System.setProperty("bot.command.0", config.botACommand);
        System.setProperty("bot.command.1", config.botBCommand);
        ExternalBotPlayer.resetSlots();

        MultiplayerGameRunner runner = new MultiplayerGameRunner();
        runner.addAgent(ExternalBotPlayer.class, config.botAName, null);
        runner.addAgent(ExternalBotPlayer.class, config.botBName, null);
        runner.setSeed(config.seed);

        GameResult raw;
        try {
            raw = runner.simulate();
        } catch (UnsupportedOperationException ignored) {
            raw = extractGameResult(runner);
            if (raw == null) {
                throw ignored;
            }
        }
        NormalizedMatch normalized = normalize(config, raw);
        return new MatchArtifacts(raw, normalized);
    }

    static NormalizedMatch normalize(MatchConfig config, GameResult raw) {
        AgentContext botA = resolveAgent(raw, config.botAName, 0);
        AgentContext botB = resolveAgent(raw, config.botBName, 1);

        NormalizedMatch normalized = new NormalizedMatch();
        normalized.generatedAtUtc = Instant.now().toString();
        normalized.seed = config.seed;
        normalized.league = config.league;
        normalized.seat = config.seatLabel;
        normalized.failCause = raw.failCause;
        normalized.summaries = raw.summaries == null ? Collections.<String>emptyList() : raw.summaries;
        String summaryText = joinLines(normalized.summaries);

        normalized.botA = buildBotState(botA, raw, summaryText);
        normalized.botB = buildBotState(botB, raw, summaryText);
        normalized.scoreDiff = normalized.botA.score - normalized.botB.score;

        if (normalized.botA.score > normalized.botB.score) {
            normalized.winner = normalized.botA.name;
        } else if (normalized.botB.score > normalized.botA.score) {
            normalized.winner = normalized.botB.name;
        } else {
            normalized.winner = "DRAW";
        }

        normalized.botA.matchPoints = normalized.winner.equals(normalized.botA.name) ? 1.0 : normalized.winner.equals("DRAW") ? 0.5 : 0.0;
        normalized.botB.matchPoints = normalized.winner.equals(normalized.botB.name) ? 1.0 : normalized.winner.equals("DRAW") ? 0.5 : 0.0;

        return normalized;
    }

    private static BotState buildBotState(AgentContext agent, GameResult raw, String summaryText) {
        BotState state = new BotState();
        state.name = agent.name;
        state.index = agent.index;
        state.agentId = agent.agentId;
        state.score = lookupScore(raw, agent);
        state.errors = lookupMessages(raw.errors, agent);

        String failureText = lower(
                safe(raw.failCause) + "\n"
                        + joinLines(state.errors) + "\n"
                        + safe(summaryText)
        );

        state.timeout = failureText.contains("timeout");
        state.invalidAction = failureText.contains("invalid")
                || failureText.contains("expecting a")
                || failureText.contains("max 20 steps")
                || failureText.contains("can't \"")
                || failureText.contains("wrong output")
                || failureText.contains("invalid input");
        state.crash = failureText.contains("exception")
                || failureText.contains("could not start")
                || failureText.contains("terminated")
                || failureText.contains("cannot run program");

        return state;
    }

    private static AgentContext resolveAgent(GameResult raw, String expectedName, int fallbackIndex) {
        if (raw.agents != null) {
            for (AgentDto agent : raw.agents) {
                if (expectedName.equals(agent.name)) {
                    return new AgentContext(agent.index, agent.agentId, agent.name);
                }
            }
            for (AgentDto agent : raw.agents) {
                if (agent.index == fallbackIndex) {
                    return new AgentContext(agent.index, agent.agentId, agent.name);
                }
            }
        }

        return new AgentContext(fallbackIndex, fallbackIndex, expectedName);
    }

    private static int lookupScore(GameResult raw, AgentContext agent) {
        if (raw.scores == null) {
            return 0;
        }

        Integer byIndex = raw.scores.get(agent.index);
        if (byIndex != null) {
            return byIndex;
        }

        Integer byAgentId = raw.scores.get(agent.agentId);
        if (byAgentId != null) {
            return byAgentId;
        }

        return 0;
    }

    private static List<String> lookupMessages(Map<String, List<String>> map, AgentContext agent) {
        if (map == null || map.isEmpty()) {
            return Collections.emptyList();
        }

        LinkedHashSet<String> values = new LinkedHashSet<>();
        for (Map.Entry<String, List<String>> entry : map.entrySet()) {
            String key = entry.getKey();
            if (key == null) {
                continue;
            }

            boolean matches = key.equals(agent.name)
                    || key.equals(Integer.toString(agent.index))
                    || key.equals(Integer.toString(agent.agentId))
                    || key.contains(agent.name);

            if (matches && entry.getValue() != null) {
                values.addAll(entry.getValue());
            }
        }

        return new ArrayList<>(values);
    }

    private static void writeJson(String outputPath, Object payload) throws IOException {
        Path path = Paths.get(outputPath);
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(path, GSON.toJson(payload).getBytes(StandardCharsets.UTF_8));
    }

    private static String joinLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return "";
        }
        return String.join("\n", lines);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String lower(String value) {
        return safe(value).toLowerCase(Locale.ROOT);
    }

    private static GameResult extractGameResult(MultiplayerGameRunner runner) {
        try {
            Field field = runner.getClass().getSuperclass().getDeclaredField("gameResult");
            field.setAccessible(true);
            return (GameResult) field.get(runner);
        } catch (Exception ignored) {
            return null;
        }
    }

    static final class MatchArtifacts {
        final GameResult rawResult;
        final NormalizedMatch normalizedMatch;

        MatchArtifacts(GameResult rawResult, NormalizedMatch normalizedMatch) {
            this.rawResult = rawResult;
            this.normalizedMatch = normalizedMatch;
        }
    }

    static final class MatchConfig {
        final String botACommand;
        final String botBCommand;
        final String botAName;
        final String botBName;
        final long seed;
        final int league;
        final String seatLabel;
        final String normalizedOutput;
        final String rawOutput;

        MatchConfig(String botACommand, String botBCommand, String botAName, String botBName, long seed, int league,
                    String seatLabel, String normalizedOutput, String rawOutput) {
            this.botACommand = botACommand;
            this.botBCommand = botBCommand;
            this.botAName = botAName;
            this.botBName = botBName;
            this.seed = seed;
            this.league = league;
            this.seatLabel = seatLabel;
            this.normalizedOutput = normalizedOutput;
            this.rawOutput = rawOutput;
        }

        static MatchConfig fromArgs(String[] args) {
            String botACommand = null;
            String botBCommand = null;
            String botAName = "botA";
            String botBName = "botB";
            Long seed = null;
            Integer league = null;
            String seatLabel = "default";
            String normalizedOutput = null;
            String rawOutput = null;

            for (int i = 0; i < args.length; i += 2) {
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("Missing value for argument: " + args[i]);
                }

                String key = args[i];
                String value = args[i + 1];

                if ("--bot-a-cmd".equals(key)) {
                    botACommand = value;
                } else if ("--bot-b-cmd".equals(key)) {
                    botBCommand = value;
                } else if ("--bot-a-name".equals(key)) {
                    botAName = value;
                } else if ("--bot-b-name".equals(key)) {
                    botBName = value;
                } else if ("--seed".equals(key)) {
                    seed = Long.parseLong(value);
                } else if ("--league".equals(key)) {
                    league = Integer.parseInt(value);
                } else if ("--seat-label".equals(key)) {
                    seatLabel = value;
                } else if ("--normalized-output".equals(key)) {
                    normalizedOutput = value;
                } else if ("--raw-output".equals(key)) {
                    rawOutput = value;
                } else {
                    throw new IllegalArgumentException("Unknown argument: " + key);
                }
            }

            if (botACommand == null || botBCommand == null || seed == null || league == null
                    || normalizedOutput == null || rawOutput == null) {
                throw new IllegalArgumentException("Missing required arguments.");
            }

            return new MatchConfig(botACommand, botBCommand, botAName, botBName, seed, league, seatLabel, normalizedOutput, rawOutput);
        }
    }

    static final class AgentContext {
        final int index;
        final int agentId;
        final String name;

        AgentContext(int index, int agentId, String name) {
            this.index = index;
            this.agentId = agentId;
            this.name = name;
        }
    }

    static final class NormalizedMatch {
        public String generatedAtUtc;
        public long seed;
        public int league;
        public String seat;
        public String winner;
        public int scoreDiff;
        public String failCause;
        public List<String> summaries;
        public BotState botA;
        public BotState botB;
    }

    static final class BotState {
        public String name;
        public int index;
        public int agentId;
        public int score;
        public double matchPoints;
        public boolean timeout;
        public boolean invalidAction;
        public boolean crash;
        public List<String> errors;
    }
}
