// Main.java
public class Main {
    public static void main(String[] args) throws InterruptedException {
        System.out.println("========== 1. SYNCHRONIZED ==========");
        runDemo(new SynchronizedBuffer());

        System.out.println("\n========== 2. REENTRANTLOCK ==========");
        runDemo(new ReentrantLockBuffer());

        System.out.println("\n========== 3. SEMAPHORE ==========");
        runDemo(new SemaphoreBuffer());

        System.out.println("\n========== 4. BLOCKINGQUEUE ==========");
        runDemo(new BlockingQueueBuffer());
    }

    // Generic runner — works with any Buffer implementation
    private static void runDemo(Buffer buffer) throws InterruptedException {
        Thread producer = new Thread(new Producer(buffer, "Producer"));
        Thread consumer = new Thread(new Consumer(buffer, "Consumer"));

        producer.start();
        consumer.start();

        // Wait for both to finish before running next demo
        producer.join();
        consumer.join();
    }
}