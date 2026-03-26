import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.concurrent.atomic.AtomicInteger;

public class ExternalBotPlayer {
    private static final AtomicInteger NEXT_SLOT = new AtomicInteger(0);

    public static void resetSlots() {
        NEXT_SLOT.set(0);
    }

    public static void main(String[] args) throws Exception {
        int slot = NEXT_SLOT.getAndIncrement();
        String command = System.getProperty("bot.command." + slot);
        if (command == null || command.trim().isEmpty()) {
            throw new IllegalStateException("Missing bot command for slot " + slot);
        }

        Process process = new ProcessBuilder("cmd.exe", "/c", command).start();
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override
            public void run() {
                process.destroy();
                if (process.isAlive()) {
                    process.destroyForcibly();
                }
            }
        }));

        Thread stderrPump = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    pump(process.getErrorStream(), System.err);
                } catch (IOException ignored) {
                }
            }
        });
        stderrPump.setDaemon(true);
        stderrPump.start();

        BufferedReader controllerInput = new BufferedReader(new InputStreamReader(System.in));
        BufferedWriter botInput = new BufferedWriter(new OutputStreamWriter(process.getOutputStream()));
        Thread stdinPump = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String line;
                    while ((line = controllerInput.readLine()) != null) {
                        botInput.write(line);
                        botInput.newLine();
                        botInput.flush();
                    }
                } catch (IOException ignored) {
                } finally {
                    try {
                        botInput.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        });
        stdinPump.setDaemon(true);
        stdinPump.start();

        pump(process.getInputStream(), System.out);
        process.destroy();
        if (process.isAlive()) {
            process.destroyForcibly();
        }
    }

    private static void pump(java.io.InputStream source, java.io.PrintStream destination) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(source));
        String line;
        while ((line = reader.readLine()) != null) {
            destination.println(line);
            destination.flush();
        }
    }
}
