public class SynchronizedBuffer implements Buffer{
    private final int[] slots = new int[5];
    private int idx = 0;

    @Override
    public synchronized void produce(int item) throws InterruptedException {
        while (idx >= 5) {
            System.out.println("[Sync] Buffer full, producer waiting...");
            wait();
        }
        slots[idx++] = item;
        System.out.println("[Sync] Produced: " + item + " | idx: " + idx);
        notifyAll();
    }

    @Override
    public synchronized int consume() throws InterruptedException {
        while (idx <= 0) {
            System.out.println("[Sync] Buffer empty, consumer waiting...");
            wait();
        }
        int item = slots[--idx];
        System.out.println("[Sync] Consumed: " + item + " | idx: " + idx);
        notifyAll();
        return item;
    }
}
