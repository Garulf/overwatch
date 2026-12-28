/**
 * @file VideoFormats.h
 * @brief Internal codec negotiation and GameStream wire-format helpers.
 */
#pragma once

#include "Limelight.h"

/**
 * @brief Choose a mutually supported codec without giving legacy codecs precedence.
 *
 * @param supportedVideoFormats Client decoder capability mask.
 * @param serverCodecModeSupport Host codec capability mask; zero permits baseline profiles on older hosts.
 * @param sdpPayload RTSP DESCRIBE payload advertising the host codecs.
 * @return One VIDEO_FORMAT value, or zero when no supported codec is available.
 */
int chooseVideoFormat(int supportedVideoFormats, int serverCodecModeSupport, const char* sdpPayload);

// The codecs in the host's x-ow-video.sdrTenBit attribute
#define SDR_TEN_BIT_HEVC 0x1
#define SDR_TEN_BIT_AV1 0x2

/**
 * @brief Choose a codec for SDR, with 10 bits only where the host announces that.
 *
 * Any other host would take a 10-bit format for HDR.
 *
 * @param tenBitCodecs SDR_TEN_BIT mask the host announced, or zero.
 * @return Like chooseVideoFormat().
 */
int chooseSdrVideoFormat(int supportedVideoFormats, int serverCodecModeSupport, const char* sdpPayload, uint32_t tenBitCodecs);

/**
 * @brief Map a negotiated codec to its GameStream bitStreamFormat value.
 *
 * @param videoFormat One negotiated VIDEO_FORMAT value.
 * @return Wire value from zero through four, or -1 for an invalid format.
 */
int getVideoBitStreamFormat(int videoFormat);
