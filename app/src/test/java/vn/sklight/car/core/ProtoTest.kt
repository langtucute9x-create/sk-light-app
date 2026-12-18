package vn.sklight.car.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import vn.sklight.car.proto.AVChannel
import vn.sklight.car.proto.AVStreamType
import vn.sklight.car.proto.ChannelDescriptor
import vn.sklight.car.proto.ServiceDiscoveryResponse
import vn.sklight.car.proto.VideoConfig
import vn.sklight.car.proto.VideoFps
import vn.sklight.car.proto.VideoResolution
import org.junit.Test

class ProtoTest {
    @Test
    fun serviceDiscoveryResponseRoundTripWithTwoVideoConfigs() {
        val video = AVChannel.newBuilder()
            .setStreamType(AVStreamType.AV_STREAM_VIDEO)
            .addVideoConfigs(
                VideoConfig.newBuilder()
                    .setVideoResolution(VideoResolution.VIDEO_800x480)
                    .setVideoFps(VideoFps.VIDEO_FPS_30)
                    .setMarginWidth(0).setMarginHeight(0).setDpi(140).build()
            )
            .addVideoConfigs(
                VideoConfig.newBuilder()
                    .setVideoResolution(VideoResolution.VIDEO_1280x720)
                    .setVideoFps(VideoFps.VIDEO_FPS_60)
                    .setMarginWidth(10).setMarginHeight(20).setDpi(160).build()
            )
            .build()
        val resp = ServiceDiscoveryResponse.newBuilder()
            .addChannels(ChannelDescriptor.newBuilder().setChannelId(3).setAvChannel(video))
            .build()

        val parsed = ServiceDiscoveryResponse.parseFrom(resp.toByteArray())

        assertEquals(1, parsed.channelsCount)
        val ch = parsed.getChannels(0)
        assertEquals(3, ch.channelId)
        assertTrue(ch.hasAvChannel())
        assertEquals(AVStreamType.AV_STREAM_VIDEO, ch.avChannel.streamType)
        assertEquals(2, ch.avChannel.videoConfigsCount)
        assertEquals(VideoResolution.VIDEO_800x480, ch.avChannel.getVideoConfigs(0).videoResolution)
        assertEquals(VideoResolution.VIDEO_1280x720, ch.avChannel.getVideoConfigs(1).videoResolution)
        assertEquals(VideoFps.VIDEO_FPS_60, ch.avChannel.getVideoConfigs(1).videoFps)
        assertEquals(10, ch.avChannel.getVideoConfigs(1).marginWidth)
        assertEquals(20, ch.avChannel.getVideoConfigs(1).marginHeight)
        assertEquals(160, ch.avChannel.getVideoConfigs(1).dpi)
    }
}
