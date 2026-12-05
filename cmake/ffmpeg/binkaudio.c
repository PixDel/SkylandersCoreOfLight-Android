// FFmpeg's Bink audio decoders (libavcodec/binkaudio.c) with both variants on: the SDK's generated config
// (thirdparty/FFmpeg/config_android_aarch64.h) leaves them off, and binkaudio.c picks its transform by them.
#include "config.h"
#undef CONFIG_BINKAUDIO_DCT_DECODER
#define CONFIG_BINKAUDIO_DCT_DECODER 1
#undef CONFIG_BINKAUDIO_RDFT_DECODER
#define CONFIG_BINKAUDIO_RDFT_DECODER 1
#include "libavcodec/binkaudio.c"
