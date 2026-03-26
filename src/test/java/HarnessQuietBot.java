import java.util.Scanner;

public class HarnessQuietBot {
    public static void main(String[] args) {
        Scanner in = new Scanner(System.in);

        while (true) {
            int turnType = in.nextInt();
            for (int row = 0; row < 7; row++) {
                for (int column = 0; column < 7; column++) {
                    in.next();
                }
            }

            for (int player = 0; player < 2; player++) {
                in.nextInt();
                in.nextInt();
                in.nextInt();
                in.next();
            }

            int numItems = in.nextInt();
            for (int item = 0; item < numItems; item++) {
                in.next();
                in.nextInt();
                in.nextInt();
                in.nextInt();
            }

            int numQuests = in.nextInt();
            for (int quest = 0; quest < numQuests; quest++) {
                in.next();
                in.nextInt();
            }

            if (turnType == 0) {
                System.out.println("PUSH 0 DOWN");
            } else {
                System.out.println("PASS");
            }
        }
    }
}
