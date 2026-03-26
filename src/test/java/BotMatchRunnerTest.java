import org.junit.Test;

import java.nio.file.Paths;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class BotMatchRunnerTest {
    @Test
    public void simulateShouldProduceStructuredResult() {
        BotMatchRunner.MatchConfig config = new BotMatchRunner.MatchConfig(
                buildJavaCommand("HarnessQuietBot"),
                buildJavaCommand("HarnessQuietBot"),
                "player1",
                "player2",
                20L,
                1,
                "test",
                Paths.get("target", "tmp", "match.json").toString(),
                Paths.get("target", "tmp", "raw.json").toString()
        );

        BotMatchRunner.MatchArtifacts result = BotMatchRunner.run(config);

        assertNotNull(result.rawResult);
        assertNotNull(result.normalizedMatch);
        assertEquals("player1", result.normalizedMatch.botA.name);
        assertEquals("player2", result.normalizedMatch.botB.name);
        assertNotNull(result.normalizedMatch.winner);
        assertTrue(result.rawResult.agents.size() == 2);
    }

    private static String buildJavaCommand(String className) {
        String javaBin = Paths.get(System.getProperty("java.home"), "bin", "java.exe").toString();
        String classPath = System.getProperty("java.class.path");
        return String.format("\"%s\" -cp \"%s\" %s", javaBin, classPath, className);
    }
}
