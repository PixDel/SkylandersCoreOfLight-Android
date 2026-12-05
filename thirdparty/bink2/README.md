# Bink 2 video decoder

`bink2.c`, `bink2.h`, `bink2f.h`, `bink2g.h`: Paul B Mahol's Bink 2 decoder for FFmpeg (based on Konstantin
Shishkov's 2014 work), as posted to ffmpeg-devel on 2022-06-01 ("avcodec: add bink2 video decoder",
https://patchwork.ffmpeg.org/project/ffmpeg/patch/20220601104105.141843-1-onemda@gmail.com/). It was never merged
into FFmpeg. LGPL 2.1 or later, like FFmpeg.

Changed here: the codec's declaration for FFmpeg 4.4 (thirdparty/FFmpeg) instead of 5.1, see the end of `bink2.c`.
Built into libbinkvideo.so by cmake/ffmpeg_bink.cmake for the bottom screen's videos (Giants, Swap Force, Trap Team).
