package org.valkyrienskies.mod.compat

import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty

object LoadedMods {

    @JvmStatic
    val iris by CompatInfo("net.coderbot.iris.Iris")

    @JvmStatic
    val create by CompatInfo("com.simibubi.create.Create")

    @JvmStatic
    val flywheel by CompatInfo("com.jozufozu.flywheel.Flywheel")

    @JvmStatic
    val nvidium by CompatInfo("me.cortex.nvidium.Nvidium")

    class CompatInfo(private val className: String) : ReadOnlyProperty<Any?, Boolean> {
        private var isLoaded: Boolean? = null

        override fun getValue(thisRef: Any?, property: KProperty<*>): Boolean {
            if (isLoaded == null) {
                isLoaded = try {
                    Class.forName(className, false, LoadedMods::class.java.classLoader)
                    true
                } catch (ex: ClassNotFoundException) {
                    false
                }
            }
            return isLoaded!!
        }
    }
}
