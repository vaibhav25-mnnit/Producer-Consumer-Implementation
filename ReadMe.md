# 🔐 Java Concurrency — Locks & Producer-Consumer

> A complete guide to understanding locks, synchronization, and the classic Producer-Consumer problem in Java.
> From first principles to production-ready code.

---

## 📚 Table of Contents

1. [The Problem — Why Do We Need Locks?](#1-the-problem--why-do-we-need-locks)
2. [The Producer-Consumer Problem](#2-the-producer-consumer-problem)
3. [Common Bugs in Naive Implementations](#3-common-bugs-in-naive-implementations)
4. [wait() and notifyAll() — The Foundation](#4-wait-and-notifyall--the-foundation)
5. [Why while and not if?](#5-why-while-and-not-if)
6. [Mutex vs Semaphore](#6-mutex-vs-semaphore)
7. [Types of Locks in Java](#7-types-of-locks-in-java)
8. [Implementation — All 4 Lock Types](#8-implementation--all-4-lock-types)
9. [When to Use What](#9-when-to-use-what)
10. [Quick Revision Cheatsheet](#10-quick-revision-cheatsheet)

---

## 1. The Problem — Why Do We Need Locks?

When multiple threads access **shared state** simultaneously, data corruption happens.

```
Thread-A reads  idx = 5
Thread-B reads  idx = 5   ← reads stale value before A writes
Thread-A writes idx = 6
Thread-B writes idx = 6   ← overwrites A, one increment is lost!

Expected: idx = 7
Actual:   idx = 6  ← RACE CONDITION
```

A **lock** ensures only one thread accesses the shared state at a time — turning
the interleaved chaos above into a clean sequential operation.

---

## 2. The Producer-Consumer Problem

A classic concurrency problem with:
- A **shared buffer** of fixed size (e.g. 10 slots)
- **Producer threads** that add items to the buffer
- **Consumer threads** that remove items from the buffer

Two edge cases must be handled:
| Situation | Producer should... | Consumer should... |
|---|---|---|
| Buffer is **full** | Wait until space is available | — |
| Buffer is **empty** | — | Wait until item is available |

### Architecture

```
┌──────────────────────────────────────────────────────────┐
│                        Main.java                         │
│                                                          │
│   SharedResource resource = new SharedResource();        │
│                          │                               │
│          ┌───────────────┴────────────────┐              │
│          ▼                                ▼              │
│   new Producer(resource)          new Consumer(resource) │
│          │                                │              │
│          └───────────────┬────────────────┘              │
│                          ▼                               │
│               ┌─────────────────┐                        │
│               │  SharedResource │                        │
│               │  int[] slots    │                        │
│               │  int idx        │                        │
│               └─────────────────┘                        │
└──────────────────────────────────────────────────────────┘
```

> ⚠️ **Critical**: Producer and Consumer MUST share the **same** `SharedResource` instance.
> Passing separate instances means they operate on completely different buffers — no coordination happens.

---

## 3. Common Bugs in Naive Implementations

### Bug 1 — Separate SharedResource Instances

```java
// ❌ WRONG — each has its own buffer, they never interact
public class Producer implements Runnable {
    SharedResource resource = new SharedResource(); // own instance
}
public class Consumer implements Runnable {
    SharedResource resource = new SharedResource(); // own instance
}

// ✅ CORRECT — inject the same instance via constructor
public class Producer implements Runnable {
    private final SharedResource resource;
    public Producer(SharedResource resource) { this.resource = resource; }
}

// Main.java
SharedResource resource = new SharedResource(); // ONE shared instance
new Thread(new Producer(resource)).start();
new Thread(new Consumer(resource)).start();
```

### Bug 2 — `static` index with non-static array

```java
// ❌ WRONG
static int idx = 0;      // shared across ALL instances of the class
int[] slots = new int[10]; // per-instance array

// If two separate instances exist, idx is shared but slots[] are not.
// idx goes to -1 on one instance → ArrayIndexOutOfBoundsException on the other.

// ✅ CORRECT — both should be instance variables
int idx = 0;
int[] slots = new int[10];
```

### Bug 3 — Wrong index in consume()

```java
// ❌ WRONG — reads the slot AFTER the last produced item
public int consume() {
    int item = slots[idx]; // idx points to next EMPTY slot, not last filled
    idx--;
    return item;
}

// ✅ CORRECT — decrement first, then read
public int consume() {
    idx--;
    int item = slots[idx]; // now points to last filled slot
    return item;
}
```

### Bug 4 — Early return instead of wait()

```java
// ❌ WRONG — item is silently dropped, no blocking
public synchronized void produce(int item) {
    if (idx >= 10) {
        System.out.println("Buffer full, skipping!");
        return; // item is LOST FOREVER
    }
    slots[idx++] = item;
}

// ✅ CORRECT — thread blocks until space is available
public synchronized void produce(int item) throws InterruptedException {
    while (idx >= 10) {
        wait(); // releases lock, sleeps, retries when notified
    }
    slots[idx++] = item;
    notifyAll();
}
```

> **Early return vs wait():**
> - Early return = forgetful waiter who walks away without bringing your food
> - wait() = waiter places your order and waits in standby until kitchen is ready

---

## 4. wait() and notifyAll() — The Foundation

### What wait() does (3 things atomically)
1. **Releases** the lock on the object
2. **Pauses** the thread (moves it to wait set)
3. **Re-acquires** the lock only when notified

```
Thread calls wait()
    │
    ├─► Releases lock          ← other threads can now enter synchronized block
    ├─► Thread goes to sleep   ← removed from scheduler, 0 CPU usage
    └─► Wakes up on notify()   ← re-acquires lock before continuing
```

### What notifyAll() does

Wakes up **all** threads currently in the wait set. They then compete to re-acquire the lock one at a time.

```
notifyAll() called
    │
    ├─► Thread-A moves from wait set → entry set (competing for lock)
    ├─► Thread-B moves from wait set → entry set
    └─► Thread-C moves from wait set → entry set
              │
              └─► One wins lock → re-checks while condition → proceeds or waits again
```

### notify() vs notifyAll()

| | `notify()` | `notifyAll()` |
|---|---|---|
| Wakes up | One random thread | All waiting threads |
| Risk | Starvation (wrong thread wakes) | Unnecessary wakeups |
| Usage | Rare, only when all waiters are identical | Preferred default |

---

## 5. Why `while` and not `if`?

This is one of the most important rules in Java concurrency.

### The Problem with `if`

Scenario: 2 consumers waiting, producer produces **1 item**, calls `notifyAll()`.

```
Both consumers wake up and race for lock.

Consumer-1 wins → consumes item → idx = 0
Consumer-2 wins lock next...

// With if ❌
if (idx <= 0) { wait(); }   // already passed this check when it woke up!
int item = slots[--idx];    // idx is 0 → slots[-1] → ArrayIndexOutOfBoundsException 💥

// With while ✅
while (idx <= 0) { wait(); } // re-checks → idx==0 → goes back to sleep 😴
```

### Same applies to Producer side

Scenario: 2 producers waiting, consumer consumes **1 item**, calls `notifyAll()`.

```
Both producers wake up and race for lock.

Producer-1 wins → produces item → idx = 10 (full again)
Producer-2 wins lock next...

// With if ❌
if (idx >= 10) { wait(); }  // already passed! Goes straight to produce
slots[idx++] = item;        // idx is 10 → slots[10] → ArrayIndexOutOfBoundsException 💥

// With while ✅
while (idx >= 10) { wait(); } // re-checks → idx==10 → goes back to sleep 😴
```

### The Golden Rule

> **Always use `while` with `wait()`.**
> By the time you wake up, another thread may have already consumed the resource
> you were waiting for. Always re-verify.

Java's own documentation states:
> *"Always invoke wait inside a loop that tests for the condition being waited for."*

This also guards against **spurious wakeups** — the JVM can occasionally wake up
a thread for no reason. `while` handles this transparently; `if` does not.

---

## 6. Mutex vs Semaphore

### The Core Difference

| Property | Mutex | Semaphore |
|---|---|---|
| Count | Always 1 (binary) | 1 to N |
| Ownership | ✅ Only acquirer can release | ❌ Any thread can release |
| Purpose | Mutual exclusion | Signalling + rate limiting |
| Reentrant | Yes (`ReentrantLock`) | No |
| Release by another thread | 💥 Exception | ✅ Valid |

### Real World Analogy

- **Mutex** = Personal locker key. Only you can lock and unlock your own locker.
- **Semaphore** = Parking lot with N spots. You take a token when entering,
  anyone can return a token. The lot doesn't care who returns it.

### In Java — There Is No `Mutex` Class

Mutex behaviour is achieved via:
```java
// Way 1 — implicit mutex
public synchronized void method() { ... }

// Way 2 — explicit mutex
ReentrantLock lock = new ReentrantLock();
lock.lock();
try { ... } finally { lock.unlock(); } // MUST be same thread that unlocks
```

### What Reentrant Means

The same thread can acquire the same lock **multiple times** without deadlocking itself:

```java
// Thread-A calls methodA which calls methodB, both synchronized on same lock
lock.lock(); // hold count = 1
    lock.lock(); // hold count = 2 — same thread, allowed ✅
    lock.unlock(); // hold count = 1
lock.unlock(); // hold count = 0 — fully released
```

A plain binary semaphore is **not reentrant** — same thread calling `acquire()` twice
deadlocks itself.

### Semaphore Has No Ownership — Power and Danger

```java
Semaphore sem = new Semaphore(1);

// Thread-A acquires
sem.acquire();

// Thread-B releases — perfectly valid, no exception
sem.release(); // ← this is why semaphore is used for SIGNALLING between threads
```

In producer-consumer you need **both**:
```
Semaphore → signalling (producer signals consumer that item is ready)
Mutex     → mutual exclusion (protecting shared buffer from concurrent access)
```

---

## 7. Types of Locks in Java

```
┌─────────────────────────────────────────────────────────────────────┐
│                      Java Lock Hierarchy                            │
│                                                                     │
│  synchronized          → Intrinsic monitor lock. Simplest.          │
│  ReentrantLock         → Explicit lock. Fairness. Multiple          │
│                           conditions. tryLock with timeout.         │
│  ReadWriteLock         → Separate read/write locks.                 │
│                           Multiple readers OR one writer.           │
│  StampedLock           → Optimistic reads. Highest performance      │
│                           for read-heavy workloads.                 │
│  Semaphore             → Counting permits. Signalling between        │
│                           threads. No ownership.                    │
│  BlockingQueue         → Built-in producer-consumer abstraction.    │
│                           All locking handled internally.           │
└─────────────────────────────────────────────────────────────────────┘
```

---

## 8. Implementation — All 4 Lock Types

### Common Interface

```java
// Buffer.java
public interface Buffer {
    void produce(int item) throws InterruptedException;
    int consume() throws InterruptedException;
}
```

---

### Implementation 1 — `synchronized`

```java
public class SynchronizedBuffer implements Buffer {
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
```

**How it works:**
- `synchronized` acquires the object's intrinsic monitor lock
- `wait()` releases lock + sleeps. `notifyAll()` wakes all waiters
- Simplest to write, JVM manages everything

**Limitation:** `notifyAll()` wakes up ALL threads — producers and consumers both.
Unnecessary wakeups when you only needed to wake one side.

---

### Implementation 2 — `ReentrantLock` with `Condition`

```java
public class ReentrantLockBuffer implements Buffer {
    private final int[] slots = new int[5];
    private int idx = 0;

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notFull  = lock.newCondition(); // producers wait here
    private final Condition notEmpty = lock.newCondition(); // consumers wait here

    @Override
    public void produce(int item) throws InterruptedException {
        lock.lock();
        try {
            while (idx >= 5) {
                System.out.println("[ReentrantLock] Buffer full, producer waiting...");
                notFull.await();       // only producers sleep here
            }
            slots[idx++] = item;
            System.out.println("[ReentrantLock] Produced: " + item + " | idx: " + idx);
            notEmpty.signal();         // wake up ONLY consumers
        } finally {
            lock.unlock();             // always in finally to guarantee unlock
        }
    }

    @Override
    public int consume() throws InterruptedException {
        lock.lock();
        try {
            while (idx <= 0) {
                System.out.println("[ReentrantLock] Buffer empty, consumer waiting...");
                notEmpty.await();      // only consumers sleep here
            }
            int item = slots[--idx];
            System.out.println("[ReentrantLock] Consumed: " + item + " | idx: " + idx);
            notFull.signal();          // wake up ONLY producers
            return item;
        } finally {
            lock.unlock();
        }
    }
}
```

**Why this is better than synchronized:**

```
synchronized + notifyAll():
    Buffer has space → notifyAll() → wakes producers AND consumers (wasteful)

ReentrantLock + 2 Conditions:
    Buffer has space → notFull.signal()  → wakes ONLY producers ✅
    Buffer has item  → notEmpty.signal() → wakes ONLY consumers ✅
```

Two conditions = **precise targeting** of which threads to wake up.

**Additional ReentrantLock features:**
```java
// Try to acquire lock without blocking
lock.tryLock();

// Try with timeout
lock.tryLock(1, TimeUnit.SECONDS);

// Fairness — threads acquire lock in order of waiting
new ReentrantLock(true); // fair lock
```

---

### Implementation 3 — `Semaphore`

```java
public class SemaphoreBuffer implements Buffer {
    private final int[] slots = new int[5];
    private int idx = 0;

    // Tracks empty slots  (producer can produce when > 0)
    private final Semaphore emptySlots  = new Semaphore(5);
    // Tracks filled slots (consumer can consume when > 0)
    private final Semaphore filledSlots = new Semaphore(0);
    // Mutual exclusion for idx and slots[]
    private final Semaphore mutex       = new Semaphore(1);

    @Override
    public void produce(int item) throws InterruptedException {
        emptySlots.acquire();   // wait for an empty slot
        mutex.acquire();        // exclusive access to buffer

        slots[idx++] = item;
        System.out.println("[Semaphore] Produced: " + item + " | idx: " + idx);

        mutex.release();        // release exclusive access
        filledSlots.release();  // signal consumer: one more item available
    }

    @Override
    public int consume() throws InterruptedException {
        filledSlots.acquire();  // wait for a filled slot
        mutex.acquire();        // exclusive access to buffer

        int item = slots[--idx];
        System.out.println("[Semaphore] Consumed: " + item + " | idx: " + idx);

        mutex.release();        // release exclusive access
        emptySlots.release();   // signal producer: one more slot free
        return item;
    }
}
```

**Mental model:**

```
emptySlots  starts at 5 → producer blocks after 5 produces with no consumption
filledSlots starts at 0 → consumer blocks immediately until producer fills one

Producer produces:  emptySlots-- , filledSlots++
Consumer consumes:  filledSlots-- , emptySlots++
```

**Why mutex is needed separately:**
Semaphore handles *counting* but not *mutual exclusion* of the buffer access itself.
Without mutex, two producers could both pass `emptySlots.acquire()` and corrupt
`idx` simultaneously.

**Key difference from mutex:**
```java
// In Semaphore — cross-thread release is valid and intentional
emptySlots.acquire(); // producer acquires
emptySlots.release(); // consumer releases ← different thread, perfectly fine ✅

// In ReentrantLock — only the acquiring thread can release
lock.lock();          // Thread-A
lock.unlock();        // must be Thread-A, Thread-B would throw exception 💥
```

---

### Implementation 4 — `BlockingQueue`

```java
public class BlockingQueueBuffer implements Buffer {
    // ArrayBlockingQueue handles all locking and blocking internally
    private final BlockingQueue<Integer> queue = new ArrayBlockingQueue<>(5);

    @Override
    public void produce(int item) throws InterruptedException {
        queue.put(item);  // blocks automatically if full
        System.out.println("[BlockingQueue] Produced: " + item + " | size: " + queue.size());
    }

    @Override
    public int consume() throws InterruptedException {
        int item = queue.take(); // blocks automatically if empty
        System.out.println("[BlockingQueue] Consumed: " + item + " | size: " + queue.size());
        return item;
    }
}
```

`put()` blocks when full. `take()` blocks when empty. Everything else is handled internally.
This is what you'd use in production code.

---

### Producer and Consumer (Works with All 4)

```java
// Producer.java
public class Producer implements Runnable {
    private final Buffer buffer;  // ← final, injected via constructor
    private final String name;

    public Producer(Buffer buffer, String name) {
        this.buffer = buffer;
        this.name = name;
    }

    @Override
    public void run() {
        for (int i = 1; i <= 10; i++) {
            try {
                buffer.produce(i);
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); // restore interrupted flag
                System.out.println(name + " interrupted");
            }
        }
        System.out.println(name + " finished.");
    }
}

// Consumer.java
public class Consumer implements Runnable {
    private final Buffer buffer;  // ← final, injected via constructor
    private final String name;

    public Consumer(Buffer buffer, String name) {
        this.buffer = buffer;
        this.name = name;
    }

    @Override
    public void run() {
        for (int i = 1; i <= 10; i++) {
            try {
                buffer.consume();
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                System.out.println(name + " interrupted");
            }
        }
        System.out.println(name + " finished.");
    }
}
```

---

### Main.java

```java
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

    private static void runDemo(Buffer buffer) throws InterruptedException {
        Thread producer = new Thread(new Producer(buffer, "Producer"));
        Thread consumer = new Thread(new Consumer(buffer, "Consumer"));

        producer.start();
        consumer.start();

        producer.join(); // main thread waits for producer to finish
        consumer.join(); // main thread waits for consumer to finish
        // next demo starts only after both finish
    }
}
```

**Thread count:** This creates 8 threads total (2 per demo), but only **2 are active at any time** due to `join()`.

```
Demo 1 → Producer-1 + Consumer-1 finish → Demo 2 starts
Demo 2 → Producer-2 + Consumer-2 finish → Demo 3 starts
...
```

---

## 9. When to Use What

```
synchronized
    ✅ Simple mutual exclusion
    ✅ Learning / quick implementation
    ❌ Can't do tryLock, fairness, or multiple conditions

ReentrantLock
    ✅ Need tryLock with timeout
    ✅ Need fairness (threads acquire in order)
    ✅ Need multiple conditions (precise wakeup targeting)
    ❌ More verbose, must manually unlock

Semaphore
    ✅ Controlling number of concurrent accesses (e.g. max 3 DB connections)
    ✅ Signalling between threads (cross-thread release)
    ❌ Not for mutual exclusion alone (needs separate mutex)
    ❌ Not reentrant

BlockingQueue
    ✅ Production code
    ✅ Cleanest producer-consumer with zero boilerplate
    ✅ Thread-safe, battle-tested
    ❌ Less educational — hides all the mechanics

ReadWriteLock
    ✅ Read-heavy workloads (multiple readers allowed simultaneously)
    ✅ Writes are still exclusive
    ❌ Overkill for simple mutual exclusion

StampedLock
    ✅ Performance-critical read-heavy workloads
    ✅ Optimistic reads (no lock acquired for reads, validated later)
    ❌ Complex API, easy to misuse
```

---

## 10. Quick Revision Cheatsheet

### Core Concepts

| Concept | One Line |
|---|---|
| Race condition | Two threads read-modify-write shared state simultaneously |
| Mutex | Only one thread at a time, owner must release |
| Semaphore | Counting permits, any thread can release |
| wait() | Release lock + sleep until notified |
| notifyAll() | Wake all waiting threads, they re-compete for lock |
| while + wait() | Re-check condition after waking — never trust `if` |
| Reentrant | Same thread can acquire same lock multiple times |
| join() | Caller blocks until the target thread finishes |

### API Quick Reference

```java
// synchronized
synchronized(obj) { obj.wait(); obj.notifyAll(); }

// ReentrantLock
lock.lock(); lock.unlock(); condition.await(); condition.signal();

// Semaphore
sem.acquire(); sem.release(); new Semaphore(N, true); // true = fair

// BlockingQueue
queue.put(item);  // blocks if full
queue.take();     // blocks if empty
queue.offer(item, 1, TimeUnit.SECONDS); // with timeout
queue.poll(1, TimeUnit.SECONDS);        // with timeout
```

### The Two Invariants to Always Maintain

```java
// 1. Always unlock in finally
lock.lock();
try { ... } finally { lock.unlock(); }

// 2. Always use while, never if, with wait()
while (conditionNotMet) { wait(); }
```

---

> Made with ❤️ by [@vaibhav25-mnnit](https://github.com/vaibhav25-mnnit)