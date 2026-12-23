package com.airia.drone.payload.obs.data

import kotlin.math.abs

class ObsData {
    private var hOffset: Double = DEF_VALUE
    private var vOffset: Double = DEF_VALUE

        companion object {
            val DEF_VALUE = 10.0

            fun offsetValid(offset: Double): Boolean {
                return abs(offset) < DEF_VALUE
            }

            fun buildEmpty(): ObsData {
                return ObsData()
            }
            
            fun build(hOffset: Double, vOffset: Double): ObsData {
                return ObsData().apply {
                    this.hOffset = hOffset
                    this.vOffset = vOffset
                }
            }
        }

        fun valid(): Boolean {
            return offsetValid(hOffset) && offsetValid(vOffset)
        }

        fun reset() {
            this.hOffset = DEF_VALUE
            this.vOffset = DEF_VALUE
        }

        fun update(other: ObsData) {
            this.hOffset = other.hOffset
            this.vOffset = other.vOffset
        }

        fun update(hOffset: Double, vOffset: Double) {
            this.hOffset = hOffset
            this.vOffset = vOffset
        }

        fun getHOffset(): Double {
            return hOffset
        }

        fun getVOffset(): Double {
            return vOffset
        }

        fun setHOffset(hOffset: Double) {
            this.hOffset = hOffset
        }

        fun setVOffset(vOffset: Double) {
            this.vOffset = vOffset
        }
        
        fun getSimpleDes(): String {
            return "[$hOffset, $vOffset]"
        }

        override fun toString(): String {
            return "ObsData(hOffset=$hOffset, vOffset=$vOffset)"
        }
    }