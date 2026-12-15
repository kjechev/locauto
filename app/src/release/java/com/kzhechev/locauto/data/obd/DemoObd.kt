package com.kzhechev.locauto.data.obd

import com.kzhechev.locauto.core.obd.ObdLink

/** The simulated adapter exists only in debug builds. */
internal object DemoObd {
    val adapter: ObdAdapter? = null
    fun link(): ObdLink = error("debug only")
}
