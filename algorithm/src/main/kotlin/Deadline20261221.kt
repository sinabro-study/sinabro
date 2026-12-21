import java.util.concurrent.ArrayBlockingQueue

data class Work(
    val id: String,
    val deadlineNanos: Long
)

interface Admission {
    fun submit(work: Work): Boolean
}

interface Worker {
    fun execute(work: Work)
}

class WorkManager(
    private val worker: Worker,
) : Admission {

    private val queue = ArrayBlockingQueue<Work>(100)

    override fun submit(work: Work): Boolean {
        if (isExpired(work)) {
            return false
        }

        return queue.offer(work)
    }

    fun runWorker() {
        while (!Thread.currentThread().isInterrupted) {
            val work = queue.take()

            if (isExpired(work)) {
                continue
            }

            try {
                worker.execute(work)
            } catch (e: RuntimeException) {
                println("Error: ${e.message}")
            }
        }
    }

    private fun isExpired(work: Work): Boolean {
        return System.nanoTime() - work.deadlineNanos >= 0
    }
}
