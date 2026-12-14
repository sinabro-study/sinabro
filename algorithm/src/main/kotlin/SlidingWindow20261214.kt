import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

fun interface NanoClock {
    fun now(): Long
}

class SlidingWindow20261214(
    private val limit: Int,
    private val windowNanos: Long,
    private val clock: NanoClock
) {
    private val queue = ArrayDeque<Long>()

    init {
        require(limit > 0 && windowNanos > 0)
    }

    @Synchronized
    fun tryAcquire(): Boolean {
        val time = clock.now()

        while (queue.isNotEmpty() && time - queue.first() >= windowNanos) {
            queue.removeFirst()
        }

        if (queue.size < limit) {
            queue.addLast(time)
            return true
        }

        return false
    }
}

class FakeNanoClock(
    private var time: Long = 0L
) : NanoClock {

    override fun now(): Long = time

    fun advance(nanos: Long) {
        require(nanos >= 0)
        time += nanos
    }
}

private const val MS = 1000L

fun main() {
    val clock1 = FakeNanoClock()
    val boundary = SlidingWindow20261214(3, 1000 * MS, clock1)

    check(boundary.tryAcquire())
    check(boundary.tryAcquire())
    check(boundary.tryAcquire())
    check(boundary.tryAcquire().not())

    clock1.advance(999 * MS)
    check(boundary.tryAcquire().not())

    clock1.advance(1 * MS)
    check(boundary.tryAcquire())

    val clock2 = FakeNanoClock()
    val concurrency = SlidingWindow20261214(3, 1000 * MS, clock2)
    val threadCount = 100
    val executor = Executors.newFixedThreadPool(threadCount)

    val readyLatch = CountDownLatch(threadCount)
    val startLatch = CountDownLatch(1)
    val doneLatch = CountDownLatch(threadCount)

    val accepted = AtomicInteger(0)
    val rejected = AtomicInteger(0)

    try {
        repeat(threadCount) {
            executor.submit {
                readyLatch.countDown()

                try {
                    startLatch.await()

                    if (concurrency.tryAcquire()) {
                        accepted.incrementAndGet()
                    } else {
                        rejected.incrementAndGet()
                    }
                } finally {
                    doneLatch.countDown()
                }
            }
        }

        check(readyLatch.await(5, TimeUnit.SECONDS))
        startLatch.countDown()
        check(doneLatch.await(5, TimeUnit.SECONDS))


        check(accepted.get() == 3)
        check(rejected.get() == 97)

    } finally {
        executor.shutdownNow()
    }
}
