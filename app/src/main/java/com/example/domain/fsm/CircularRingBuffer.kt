package com.example.domain.fsm

class CircularRingBuffer<T>(val capacity: Int) {
    @Suppress("UNCHECKED_CAST")
    private val array = arrayOfNulls<Any>(capacity) as Array<T?>
    private var head = 0
    private var tail = 0
    private var size = 0

    @Synchronized
    fun enqueue(item: T): Boolean {
        if (size == capacity) {
            // Memory-optimized automatic drop of oldest cell to maintain safe bounds
            dequeue()
        }
        array[tail] = item
        tail = (tail + 1) % capacity
        size++
        return true
    }

    @Synchronized
    fun dequeue(): T? {
        if (size == 0) return null
        val item = array[head]
        array[head] = null
        head = (head + 1) % capacity
        size--
        return item
    }

    @Synchronized
    fun removeAt(indexInList: Int): T? {
        if (indexInList < 0 || indexInList >= size) return null
        val actualIndex = (head + indexInList) % capacity
        val removedItem = array[actualIndex]
        
        // Compact and shift remaining cells back
        for (i in indexInList until size - 1) {
            val curr = (head + i) % capacity
            val next = (head + i + 1) % capacity
            array[curr] = array[next]
        }
        val lastIndex = (head + size - 1) % capacity
        array[lastIndex] = null
        tail = (tail - 1 + capacity) % capacity
        size--
        return removedItem
    }

    @Synchronized
    fun get(indexInList: Int): T? {
        if (indexInList < 0 || indexInList >= size) return null
        return array[(head + indexInList) % capacity]
    }

    @Synchronized
    fun toList(): List<T> {
        val list = ArrayList<T>(size)
        for (i in 0 until size) {
            val index = (head + i) % capacity
            array[index]?.let { list.add(it) }
        }
        return list
    }

    @Synchronized
    fun size() = size

    @Synchronized
    fun clear() {
        head = 0
        tail = 0
        size = 0
        array.fill(null)
    }
}
