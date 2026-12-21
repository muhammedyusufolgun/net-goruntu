#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ABI="${1:-arm64-v8a}"
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-/tmp/netg-sdk/android-ndk-r27d}}"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
API=28
case "$ABI" in
 arm64-v8a) TRIPLE=aarch64-linux-android; ARCH=aarch64; CPU=armv8-a; FAMILY=aarch64; HOST=aarch64-linux;;
 x86_64) TRIPLE=x86_64-linux-android; ARCH=x86_64; CPU=x86-64; FAMILY=x86_64; HOST=x86_64-linux;;
 *) echo "Unsupported ABI: $ABI"; exit 2;;
esac
CC="$TC/bin/${TRIPLE}${API}-clang"; CXX="$TC/bin/${TRIPLE}${API}-clang++"
AR="$TC/bin/llvm-ar"; RANLIB="$TC/bin/llvm-ranlib"; NM="$TC/bin/llvm-nm"; STRIP="$TC/bin/llvm-strip"
WORK="${CODEC_BUILD_DIR:-$ROOT/native/build}/$ABI"; DL="${CODEC_DOWNLOAD_DIR:-$ROOT/native/downloads}"
PREFIX="$WORK/prefix"; OUT="$ROOT/app/src/main/jniLibs/$ABI"
mkdir -p "$WORK" "$DL" "$PREFIX" "$OUT"
download() { local url="$1" file="$2" sha="$3"; if [[ ! -f "$file" ]]; then curl -fL --retry 3 "$url" -o "$file"; fi; echo "$sha  $file" | sha256sum -c; }
download https://ffmpeg.org/releases/ffmpeg-8.0.1.tar.xz "$DL/ffmpeg.tar.xz" 05ee0b03119b45c0bdb4df654b96802e909e0a752f72e4fe3794f487229e5a41
download https://downloads.videolan.org/pub/videolan/dav1d/1.5.2/dav1d-1.5.2.tar.xz "$DL/dav1d.tar.xz" cce88ebcffd3f790bde49caa75f97b9cc2dd54ca8f57e38c62707266ec71bc4e
download https://code.videolan.org/videolan/x264/-/archive/baee400fa9ced6f5481a728138fed6e867b0ff7f/x264-baee400fa9ced6f5481a728138fed6e867b0ff7f.tar.gz "$DL/x264.tar.gz" 436a2be54d8bc0cb05dd33ecbbcb7df9c3b57362714fcdaa3a5991189a33319b
if [[ ! -d "$WORK/ffmpeg" ]]; then mkdir -p "$WORK/ffmpeg"; tar xf "$DL/ffmpeg.tar.xz" -C "$WORK/ffmpeg" --strip-components=1; fi
if [[ ! -d "$WORK/dav1d" ]]; then mkdir -p "$WORK/dav1d"; tar xf "$DL/dav1d.tar.xz" -C "$WORK/dav1d" --strip-components=1; fi
if [[ ! -d "$WORK/x264" ]]; then mkdir -p "$WORK/x264"; tar xf "$DL/x264.tar.gz" -C "$WORK/x264" --strip-components=1; fi
JOBS="${JOBS:-$(nproc)}"
if [[ ! -f "$PREFIX/lib/libx264.a" ]]; then
 (cd "$WORK/x264"; CC="$CC" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" ./configure --prefix="$PREFIX" --host="$HOST" --sysroot="$TC/sysroot" --enable-static --enable-pic --disable-cli --disable-asm --disable-opencl; make -j"$JOBS"; make install)
fi
if [[ ! -f "$PREFIX/lib/libdav1d.a" && ! -f "$PREFIX/lib64/libdav1d.a" ]]; then
 cat > "$WORK/dav1d.cross" <<CROSS
[binaries]
c = '$CC'
cpp = '$CXX'
ar = '$AR'
strip = '$STRIP'
pkg-config = 'pkg-config'
[host_machine]
system = 'android'
cpu_family = '$FAMILY'
cpu = '$CPU'
endian = 'little'
[properties]
needs_exe_wrapper = true
CROSS
 meson setup "$WORK/dav1d-build" "$WORK/dav1d" --cross-file "$WORK/dav1d.cross" --prefix="$PREFIX" --libdir=lib --default-library=static --buildtype=release -Denable_tools=false -Denable_tests=false -Denable_asm=false
 meson compile -C "$WORK/dav1d-build" -j "$JOBS"
 meson install -C "$WORK/dav1d-build"
fi
cd "$WORK/ffmpeg"
export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig"
export PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig"
if [[ ! -f config.h ]] || ! grep -q "^#define CONFIG_ATEMPO_FILTER 1" config_components.h || ! grep -q "^#define CONFIG_HSTACK_FILTER 1" config_components.h || ! grep -q "^#define CONFIG_CAS_FILTER 1" config_components.h || ! grep -q "^#define CONFIG_SETTB_FILTER 1" config_components.h || ! grep -q "^#define CONFIG_SETTS_BSF 1" config_components.h || ! grep -q "^#define CONFIG_CONVOLUTION_FILTER 1" config_components.h || ! grep -q "^#define CONFIG_RAWVIDEO_DECODER 1" config_components.h || ! grep -q "^#define CONFIG_PERSPECTIVE_FILTER 1" config_components.h; then
 ./configure --prefix="$PREFIX" --target-os=android --arch="$ARCH" --cpu="$CPU" --enable-cross-compile --cc="$CC" --cxx="$CXX" --ar="$AR" --ranlib="$RANLIB" --nm="$NM" --strip="$STRIP" --sysroot="$TC/sysroot" --disable-shared --enable-static --disable-doc --disable-debug --disable-ffplay --disable-network --disable-autodetect --enable-pic --enable-gpl --enable-libx264 --enable-libdav1d --enable-zlib --disable-x86asm --disable-everything \
 --enable-demuxer=mov,matroska,avi,asf,mpegps,mpegts,mpegvideo,h264,hevc,vvc,ivf,obu,av1,dhav,mjpeg,mjpeg_2000,mp3,aac,flv,ogg,image2,image2pipe,rawvideo \
 --enable-decoder=h264,hevc,vvc,libdav1d,mpeg1video,mpeg2video,mpeg4,mjpeg,mjpegb,vc1,wmv1,wmv2,wmv3,h263,h263p,vp8,vp9,msmpeg4v1,msmpeg4v2,msmpeg4v3,aac,aac_latm,ac3,eac3,mp3,mp2,opus,vorbis,flac,pcm_alaw,pcm_mulaw,pcm_s16le,pcm_s16be,pcm_u8,pcm_s24le,pcm_s32le,adpcm_g726,adpcm_g726le,adpcm_ima_wav,adpcm_ima_qt,adpcm_ms,wmav1,wmav2,wmapro,amrnb,amrwb,png,rawvideo \
 --enable-parser=h264,hevc,vvc,av1,mpeg4video,mpegvideo,mjpeg,vc1,h263,vp8,vp9,aac,aac_latm,ac3,mpegaudio,opus,flac \
 --enable-muxer=mp4,mov,image2,image2pipe,null,matroska,framehash,framemd5,rawvideo \
 --enable-encoder=libx264,aac,png,wrapped_avframe,pcm_s16le,rawvideo \
 --enable-filter=buffer,buffersink,abuffer,abuffersink,eq,unsharp,cas,convolution,hqdn3d,format,scale,crop,setsar,bwdif,yadif,select,setpts,settb,aresample,asetpts,atempo,drawbox,colorchannelmixer,transpose,hflip,vflip,trim,atrim,fps,pad,split,hstack,metadata,anull,null,nullsink,anullsink,histogram,normalize,perspective \
 --enable-bsf=h264_mp4toannexb,hevc_mp4toannexb,vvc_mp4toannexb,aac_adtstoasc,extract_extradata,filter_units,vp9_superframe,av1_frame_split,setts \
 --enable-protocol=file,pipe --extra-cflags="-I$PREFIX/include -fPIE" --extra-ldflags="-L$PREFIX/lib -pie -Wl,-z,max-page-size=16384" --extra-libs="-lm"
fi
make -j"$JOBS" ffmpeg ffprobe
cp ffmpeg "$OUT/libffmpeg.so"; cp ffprobe "$OUT/libffprobe.so"
"$STRIP" --strip-unneeded "$OUT/libffmpeg.so" "$OUT/libffprobe.so"
chmod 755 "$OUT/"*.so
mkdir -p "$ROOT/native/notices"
cp "$WORK/ffmpeg/COPYING.GPLv2" "$ROOT/native/notices/FFmpeg-GPL-2.0.txt"
cp "$WORK/x264/COPYING" "$ROOT/native/notices/x264-GPL-2.0.txt"
cp "$WORK/dav1d/COPYING" "$ROOT/native/notices/dav1d-BSD.txt"
ls -lh "$OUT/"*.so
