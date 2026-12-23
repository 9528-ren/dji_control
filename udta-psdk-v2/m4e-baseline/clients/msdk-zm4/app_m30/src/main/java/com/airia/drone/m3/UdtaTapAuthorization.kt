package com.airia.drone.m3

/** Pilot selection and confirmation only. Aircraft motion requires the PSDK's authorization reply. */
internal class UdtaTapAuthorization {
    data class Selection(
        val epoch: Long,
        val id: Long,
        val klass: Int,
        val stopPercent: Int,
    )

    var current: Selection? = null
        private set

    fun select(frame: VisualFrame, target: VisualBox, stopPercent: Int, ageMs: Long): Selection? {
        clear()
        if (ageMs !in 0L..450L || frame.epoch == 0L || target.id <= 0L ||
            frame.boxes.none { it.id == target.id && it.klass == target.klass } ||
            stopPercent !in 1..90) {
            return null
        }
        return Selection(frame.epoch, target.id, target.klass, stopPercent).also { current = it }
    }

    fun confirm(selection: Selection, frame: VisualFrame?, currentPercent: Int, ageMs: Long): Selection? {
        if (current !== selection) return null
        clear()
        if (frame == null || frame.epoch != selection.epoch || currentPercent != selection.stopPercent ||
            ageMs !in 0L..450L ||
            frame.boxes.none { it.id == selection.id && it.klass == selection.klass }) {
            return null
        }
        return selection
    }

    fun clear() {
        current = null
    }
}
