import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class TwoStackQueue20261216 {

    private val lock = ReentrantLock()
    private val input = ArrayDeque<Int>()
    private val output = ArrayDeque<Int>()

    fun enqueue(value: Int) {
        lock.withLock {
            input.addLast(value)
        }
    }

    fun dequeue(): Int? {
        lock.withLock {
            if (output.isEmpty()) {
                while (input.isNotEmpty()) {
                    output.addLast(input.removeLast())
                }
            }

            return output.removeLastOrNull()
        }
    }
}
