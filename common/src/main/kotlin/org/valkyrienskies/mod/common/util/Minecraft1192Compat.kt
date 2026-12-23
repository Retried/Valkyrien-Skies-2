/**
 * Stand-ins for Minecraft methods that only exist from 1.19.3 on, with the names and signatures they have there.
 *
 * They keep the code shared with the 1.20.1 branch identical, so that changes from there can be merged with few conflicts.
 */
@file:JvmName("Minecraft1192Compat")

package org.valkyrienskies.mod.common.util

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.commands.CommandSourceStack
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import org.joml.Quaternionfc
import org.joml.Vector3f

fun CommandSourceStack.sendSuccess(message: () -> Component, broadcastToOps: Boolean) =
    sendSuccess(message(), broadcastToOps)

val BlockPos.center: Vec3 get() = Vec3.atCenterOf(this)

fun BlockState.liquid(): Boolean = material.isLiquid

val BlockState.isSolid: Boolean get() = material.isSolid

fun PoseStack.mulPose(rotation: Quaternionfc) = mulPose(rotation.toMinecraft())

fun Vec3.toVector3f() = Vector3f(x.toFloat(), y.toFloat(), z.toFloat())
