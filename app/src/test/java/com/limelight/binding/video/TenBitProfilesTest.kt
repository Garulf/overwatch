package com.limelight.binding.video

import android.media.MediaCodecInfo.CodecProfileLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class TenBitProfilesTest {
    @Test
    fun `every main 10 profile decodes ten bits`() {
        listOf(
            CodecProfileLevel.HEVCProfileMain10,
            CodecProfileLevel.HEVCProfileMain10HDR10,
            CodecProfileLevel.HEVCProfileMain10HDR10Plus,
        ).forEach { assertEquals(true, TenBitProfiles.isHevc(it)) }
        listOf(
            CodecProfileLevel.AV1ProfileMain10,
            CodecProfileLevel.AV1ProfileMain10HDR10,
            CodecProfileLevel.AV1ProfileMain10HDR10Plus,
        ).forEach { assertEquals(true, TenBitProfiles.isAv1(it)) }
    }

    @Test
    fun `the 8 bit profiles do not`() {
        assertEquals(false, TenBitProfiles.isHevc(CodecProfileLevel.HEVCProfileMain))
        assertEquals(false, TenBitProfiles.isHevc(CodecProfileLevel.HEVCProfileMainStill))
        assertEquals(false, TenBitProfiles.isAv1(CodecProfileLevel.AV1ProfileMain8))
    }
}
