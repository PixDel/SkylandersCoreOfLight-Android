extern AVCodec ff_bink2_decoder;  // thirdparty/bink2 (not in FFmpeg 4.4's allcodecs.c)

static const AVCodec* const codec_list[] = {
    &ff_bink_decoder,
    &ff_bink2_decoder,
    NULL};
