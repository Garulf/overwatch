package com.garulf.overwatch.stream

import com.garulf.overwatch.gamestream.ServerInfo
import com.limelight.binding.input.KeyboardTranslator
import com.limelight.nvstream.NvConnectionListener
import com.limelight.nvstream.av.audio.AudioRenderer
import com.limelight.nvstream.av.video.VideoDecoderRenderer
import com.limelight.nvstream.jni.MoonBridge
import java.nio.ByteBuffer

private const val KEY_DOWN: Byte = 0x03
private const val KEY_UP: Byte = 0x04
private const val PRESS: Byte = 0x07
private const val RELEASE: Byte = 0x08
private const val CAPABILITIES = (0x01 or 0x02).toShort()

/** The one place that talks to moonlight-common-c. */
object NativeStream {
    private val gate = ConnectionGate(
        interruptNative = { MoonBridge.interruptConnection() },
        stopNative = {
            MoonBridge.stopConnection()
            MoonBridge.cleanupBridge()
        },
    )

    fun coreLaunchParameters(): String = MoonBridge.getLaunchUrlQueryParameters()

    /** Blocks until the connection is up or has failed. Returns 0 on success, or null if [ticket] was dropped before. */
    fun start(
        ticket: ConnectionTicket,
        address: String,
        server: ServerInfo,
        sessionUrl: String?,
        plan: StreamPlan,
        riKey: ByteArray,
        riKeyId: Int,
        colorSpace: Int,
        colorRange: Int,
        videoCapabilities: Int,
        video: VideoDecoderRenderer,
        audio: AudioRenderer,
        listener: NvConnectionListener,
    ): Int? = gate.start(ticket) {
        MoonBridge.setupBridge(video, audio, interruptible(ticket, listener))
        MoonBridge.startConnection(
            address, server.appVersion, server.gfeVersion, sessionUrl, server.codecModeSupport.toInt(),
            plan.width, plan.height, plan.fps, plan.bitrateKbps, plan.maxBitrateKbps, plan.packetSize, plan.remoteMode,
            plan.unmarkedTraffic, plan.sdrTenBit, plan.audioConfiguration, plan.videoFormats, plan.refreshRateX100,
            riKey, ByteBuffer.allocate(16).putInt(riKeyId).array(),
            videoCapabilities, colorSpace, colorRange,
        )
    }

    private fun interruptible(ticket: ConnectionTicket, listener: NvConnectionListener) =
        object : NvConnectionListener by listener {
            override fun stageStarting(stage: String) {
                gate.interruptIfDropped(ticket)
                listener.stageStarting(stage)
            }
        }

    /** Blocks until the connection is gone. */
    fun stop(ticket: ConnectionTicket) = gate.stop(ticket)

    fun networkStats(ticket: ConnectionTicket): String? = gate.whileConnected(ticket) {
        val (socket, queue, p95, p99) = MoonBridge.getVideoQueueStats()
        val repaired = MoonBridge.getVideoPacketStats() and 0xFFFFFFFFL
        packetStatsText(socket, queue, repaired, p95, p99) + "\n" +
            lossRecoveryText(MoonBridge.isReferenceFrameInvalidationEnabled())
    }

    fun sentPackets(ticket: ConnectionTicket): SentPackets? = gate.whileConnected(ticket) {
        val counts = MoonBridge.getVideoParityStats()
        SentPackets(video = (counts ushr 32).toInt(), repair = counts.toInt())
    }

    /** True once connected if the PC can change this stream's bitrate. */
    fun canChangeBitrate(): Boolean = MoonBridge.isLiveBitrateActive()

    /** Blocks while the connection is congested. Returns false if [ticket] is gone or the PC couldn't be told. */
    fun setBitrate(ticket: ConnectionTicket, kbps: Int): Boolean =
        gate.whileConnected(ticket) { MoonBridge.setVideoBitrate(kbps) == 0 } ?: false

    /** Returns null once the connection of [ticket] is gone. */
    fun networkSample(ticket: ConnectionTicket): NetworkSample? =
        gate.whileConnected(ticket) { NetworkSample(receiveStats(), roundTrip()) }

    private fun roundTrip(): RoundTrip? {
        val info = MoonBridge.getEstimatedRttInfo()
        return if (info < 0) null else RoundTrip(ms = (info shr 32).toInt(), variationMs = info.toInt())
    }

    private fun receiveStats(): ReceiveStats {
        val (frames, lost, packets, repaired, bytes) = MoonBridge.getVideoReceiveCounts()
        return ReceiveStats(frames, lost, packets, repaired, bytes)
    }
}

class NativeSink(private val keyboard: KeyboardTranslator) : StreamSink {
    override fun controllerArrived(slot: Int, mask: Int, vendorId: Int, productId: Int, buttons: Int, rumble: Boolean) {
        val type = if (vendorId == 0) MoonBridge.LI_CTYPE_UNKNOWN else MoonBridge.guessControllerType(vendorId, productId)
        val caps = if (rumble) CAPABILITIES else MoonBridge.LI_CCAP_ANALOG_TRIGGERS
        MoonBridge.sendControllerArrivalEvent(slot.toByte(), mask.toShort(), type, buttons, caps)
    }

    override fun controller(slot: Int, mask: Int, state: PadState) {
        MoonBridge.sendMultiControllerInput(
            slot.toShort(), mask.toShort(), state.allButtons,
            state.leftTrigger.toByte(), state.rightTrigger.toByte(),
            state.leftX.toShort(), state.leftY.toShort(), state.rightX.toShort(), state.rightY.toShort(),
        )
    }

    override fun key(keyCode: Int, deviceId: Int, down: Boolean, modifiers: Int): Boolean {
        val translated = keyboard.translate(keyCode, deviceId)
        if (translated == 0.toShort()) return false
        val flags = if (keyboard.hasNormalizedMapping(keyCode, deviceId)) 0 else MoonBridge.SS_KBE_FLAG_NON_NORMALIZED.toInt()
        MoonBridge.sendKeyboardInput(translated, if (down) KEY_DOWN else KEY_UP, modifiers.toByte(), flags.toByte())
        return true
    }

    override fun mouseMove(dx: Int, dy: Int) = MoonBridge.sendMouseMove(dx.toShort(), dy.toShort())

    override fun mouseButton(button: Int, down: Boolean) =
        MoonBridge.sendMouseButton(if (down) PRESS else RELEASE, button.toByte())

    override fun scroll(amount: Int) = MoonBridge.sendMouseHighResScroll(amount.toShort())
}
