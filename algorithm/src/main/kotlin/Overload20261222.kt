import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.LongAdder

fun main() {
    val controller = OverloadController(
        workers = 1,
        queueCapacity = 3
    )

    val startLatch = CountDownLatch(1)
    val executed = AtomicBoolean(false)

    try {
        val deadline1 = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        val future1 = controller.submit(deadline1) {
            startLatch.await()
        }

        val deadline2 = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(100)
        val future2 = controller.submit(deadline2) {
            executed.set(true)
        }

        Thread.sleep(200)
        startLatch.countDown()
        future1.get(5, TimeUnit.SECONDS)

        try {
            future2.get(5, TimeUnit.SECONDS)
            error("작업 B는 만료되어야 합니다.")
        } catch (e: ExecutionException) {
            check(e.cause is TimeoutException)
        }

        check(controller.admitted.sum() == 2L)
        check(controller.rejected.sum() == 0L)
        check(controller.expired.sum() == 1L)
        check(controller.completed.sum() == 1L)
        check(controller.failed.sum() == 0L)
        check(controller.queueSize() == 0)
        check(executed.get().not())

    } finally {
        startLatch.countDown()
        controller.close()
    }
}

class OverloadController(
    workers: Int,
    queueCapacity: Int
) : AutoCloseable {

    private val executor = ThreadPoolExecutor(
        workers, workers, 0L, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(queueCapacity),
        ThreadPoolExecutor.AbortPolicy()
    )

    val admitted = LongAdder()
    val rejected = LongAdder()
    val expired = LongAdder()
    val completed = LongAdder()
    val failed = LongAdder()

    fun submit(
        deadlineNanos: Long,
        task: () -> Unit
    ): CompletableFuture<Unit> {
        val future = CompletableFuture<Unit>()

        try {
            executor.execute {
                if (System.nanoTime() - deadlineNanos >= 0) {
                    expired.increment()
                    future.completeExceptionally(TimeoutException())
                    return@execute
                }

                try {
                    task()
                    completed.increment()
                    future.complete(Unit)
                } catch (e: Exception) {
                    failed.increment()
                    future.completeExceptionally(e)
                }
            }
            admitted.increment()
        } catch (e: RejectedExecutionException) {
            rejected.increment()
            future.completeExceptionally(e)
        }

        return future
    }

    fun queueSize(): Int = executor.queue.size
    fun activeWorkers(): Int = executor.activeCount

    override fun close() {
        executor.shutdown()
    }
}
