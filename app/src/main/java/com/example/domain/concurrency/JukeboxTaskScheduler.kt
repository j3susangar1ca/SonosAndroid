package com.example.domain.concurrency

import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.PriorityBlockingQueue

enum class TaskPriority {
    IMMEDIATE_USER_CONTROL, // E.g., Direct playback, Volume, Play, Pause, Skip
    BACKGROUND_ASYNC        // E.g., Metadata pre-fetching, Sonos Network discovery, Artwork preload
}

data class JukeboxTask(
    val priority: TaskPriority,
    val description: String,
    val action: suspend () -> Unit
) : Comparable<JukeboxTask> {
    override fun compareTo(other: JukeboxTask): Int {
        // Lower ordinal (0: IMMEDIATE_USER_CONTROL) has higher priority
        return this.priority.ordinal.compareTo(other.priority.ordinal)
    }
}

class JukeboxTaskScheduler {
    // Restricted, single-purpose worker-pool, restricted to exactly a maximum of 2 concurrent threads
    private val dispatcher = Dispatchers.Default.limitedParallelism(2)
    val restrictedScope = CoroutineScope(dispatcher + SupervisorJob() + CoroutineName("SonarStreamRestrictedWorkerPool"))

    // Thread-safe Priority Queue
    private val priorityQueue = PriorityBlockingQueue<JukeboxTask>()

    // Conflated trigger Channel to signal work availability
    private val taskChannel = Channel<Unit>(Channel.CONFLATED)

    init {
        // Start two parallel consumer loops to match the 2-thread worker pool limit
        repeat(2) { workerId ->
            restrictedScope.launch {
                runWorkerLoop(workerId)
            }
        }
    }

    fun submitTask(priority: TaskPriority, description: String, action: suspend () -> Unit) {
        val task = JukeboxTask(priority, description, action)
        priorityQueue.offer(task)
        Log.d("TaskScheduler", "Submitted task [${priority.name}]: $description. Queue size: ${priorityQueue.size}")
        taskChannel.trySend(Unit)
    }

    private suspend fun runWorkerLoop(workerId: Int) {
        Log.d("TaskScheduler", "Worker $workerId loop active")
        // Loop forever for tasks
        while (active) {
            // Check if queue has tasks, if not, wait for trigger
            if (priorityQueue.isEmpty()) {
                taskChannel.receive()
            }

            val task = priorityQueue.poll()
            if (task != null) {
                Log.d("TaskScheduler", "Worker $workerId executing [${task.priority.name}]: ${task.description}")
                try {
                    task.action()
                } catch (e: Exception) {
                    Log.e("TaskScheduler", "Worker $workerId failed to execute task [${task.description}]: ${e.message}", e)
                }
            }
        }
    }

    private val active: Boolean
        get() = restrictedScope.isActive
}
