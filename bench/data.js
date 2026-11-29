window.BENCHMARK_DATA = {
  "lastUpdate": 1795961633825,
  "repoUrl": "https://github.com/PlayerAnimationLibrary/Smalt",
  "entries": {
    "Smalt A/B head (hosted runner, ns per operation)": [
      {
        "commit": {
          "author": {
            "name": "dima_dencep",
            "username": "dima-dencep",
            "email": "dima_dencep@redlance.org"
          },
          "committer": {
            "name": "dima_dencep",
            "username": "dima-dencep",
            "email": "dima_dencep@redlance.org"
          },
          "id": "006f6c04d666c7931fbb9fbd77f0635186ec0825",
          "message": "Raise Smalt for PlayerAnimationLibrary to 0.1.0-pal.2\n\nCo-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>",
          "timestamp": "2026-11-28T02:23:24Z",
          "url": "https://github.com/PlayerAnimationLibrary/Smalt/commit/006f6c04d666c7931fbb9fbd77f0635186ec0825"
        },
        "date": 1795961633226,
        "tool": "customSmallerIsBetter",
        "benches": [
          {
            "name": "com.github.auties00.smalt.audio.opus.internal.silk.SilkEncoderBenchmark.encode60s config=voiceNote",
            "value": 397555441.125,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.6%\n95% interval: -1.4% to +1.4%"
          },
          {
            "name": "com.github.auties00.smalt.audio.voice.VoiceProcessorBenchmark.frame kernels=vector scenario=double talk",
            "value": 55762.065,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.0%\n95% interval: -1.8% to +1.2%"
          },
          {
            "name": "com.github.auties00.smalt.capture.internal.convert.ConversionBenchmark.bgrx1080p kernel=vector",
            "value": 1016777.712,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +1.2%\n95% interval: +0.1% to +1.3%"
          },
          {
            "name": "com.github.auties00.smalt.capture.internal.convert.ConversionBenchmark.nv12Chroma720p kernel=vector",
            "value": 14212.879,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +9.2%\n95% interval: -9.4% to +12.8%"
          },
          {
            "name": "com.github.auties00.smalt.capture.internal.convert.ConversionBenchmark.yuy2720p kernel=vector",
            "value": 134946.326,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +5.2%\n95% interval: -1.4% to +6.8%"
          },
          {
            "name": "com.github.auties00.smalt.image.color.ColorTransformBenchmark.transform transform=p3",
            "value": 48797059.613,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -1.1%\n95% interval: -2.2% to +0.4%"
          },
          {
            "name": "com.github.auties00.smalt.image.color.ColorTransformBenchmark.transform transform=pq-16",
            "value": 581941423.312,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.4%\n95% interval: -2.0% to +0.8%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=aacenc",
            "value": 40507578.27,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.5%\n95% interval: +0.0% to +0.9%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=ac3",
            "value": 29595709.942,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.6%\n95% interval: -0.9% to +0.0%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=alacenc",
            "value": 23524085.363,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.0%\n95% interval: -0.9% to +0.2%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=amrnb",
            "value": 19598651.802,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.1%\n95% interval: -2.9% to +1.8%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=amrwb",
            "value": 47404730.006,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.1%\n95% interval: -1.7% to +2.0%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=av1enc:speed=FASTER:threads=1",
            "value": 246821930.531,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -1.4%\n95% interval: -5.6% to +4.1%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=capture",
            "value": 3150524.043,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.2%\n95% interval: -4.3% to +0.4%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=convert",
            "value": 3715917.278,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.1%\n95% interval: -2.2% to +2.6%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=dnxhddec",
            "value": 1528300.556,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.5%\n95% interval: -2.9% to -0.0%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=dnxhdenc",
            "value": 1603017.045,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +1.5%\n95% interval: -4.7% to +4.7%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=dvrec:threads=1",
            "value": 58447428.073,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.1%\n95% interval: -0.2% to +0.3%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=effects",
            "value": 13259523.612,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -1.0%\n95% interval: -2.7% to +2.4%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=flacenc",
            "value": 6919346.223,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.3%\n95% interval: -0.9% to +0.9%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=gifdec",
            "value": 4756847.744,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +1.1%\n95% interval: -5.6% to +2.4%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=h263enc:threads=1",
            "value": 147130635.75,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.0%\n95% interval: -2.9% to +0.4%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=h264dec:threads=1",
            "value": 33032498.482,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.4%\n95% interval: -0.2% to +1.2%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=h264dec:threads=2",
            "value": 19566052.348,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.1%\n95% interval: -0.8% to +0.6%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=h264enc:rt=true:threads=2",
            "value": 57232370.788,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.2%\n95% interval: -1.6% to +0.3%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=h264enc:speed=BALANCED:profile=main:threads=1",
            "value": 151210528.821,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.5%\n95% interval: -1.3% to +0.3%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=h264enc:speed=FASTEST:profile=baseline:threads=1",
            "value": 86565191.198,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.1%\n95% interval: -1.4% to +0.6%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=heaac",
            "value": 5187057.402,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.2%\n95% interval: -2.3% to +1.4%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=heaacenc",
            "value": 51315223.394,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.2%\n95% interval: -0.5% to +0.7%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=jpegsend",
            "value": 17400491.869,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -1.4%\n95% interval: -2.6% to +0.1%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=jxldecinto",
            "value": 145362210.232,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=jxlencmem",
            "value": 237651195.575,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=mp3enc",
            "value": 50367545.509,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +1.4%\n95% interval: +0.0% to +2.8%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=mpeg4dec:threads=1",
            "value": 15093412.554,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -2.6%\n95% interval: -6.5% to +3.6%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=mpeg4enc:threads=1",
            "value": 302977590.312,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.6%\n95% interval: -3.5% to +1.4%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=opuscall",
            "value": 66016018.281,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.5%\n95% interval: -1.3% to +1.4%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=opusvoice",
            "value": 58520275.901,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.4%\n95% interval: -1.0% to +0.6%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=pngdec",
            "value": 36208942.884,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +8.2%\n95% interval: +6.8% to +11.2%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=pngdecinto",
            "value": 36127621.21,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=proresdec",
            "value": 2161907.998,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.2%\n95% interval: -1.6% to +0.9%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=proresenc",
            "value": 1844330.392,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.3%\n95% interval: -1.3% to +5.7%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=resample",
            "value": 4376535.517,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +2.7%\n95% interval: -5.9% to +5.5%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=voice",
            "value": 33186382.748,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.6%\n95% interval: -1.3% to +0.5%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=vp8enc:speed=6:threads=1",
            "value": 78502093.625,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.1%\n95% interval: -0.8% to +2.4%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=vp8enc:speed=8:threads=2:resilient=false",
            "value": 61431624.564,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.5%\n95% interval: -3.1% to +1.2%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=vp9enc:speed=6:threads=1",
            "value": 220693056.5,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.1%\n95% interval: -1.2% to +0.8%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=webpanim",
            "value": 455692678.917,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.6%\n95% interval: -1.1% to +1.0%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=webpdec",
            "value": 4843844.58,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +1.7%\n95% interval: -0.9% to +2.4%"
          },
          {
            "name": "com.github.auties00.smalt.jit.JitEndToEndBenchmark.round spec=webpenc",
            "value": 174674898.083,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +4.8%\n95% interval: -0.5% to +8.2%"
          },
          {
            "name": "com.github.auties00.smalt.video.h264.H264DecoderBenchmark.decode stream=720p-baseline-cavlc threads=1",
            "value": 841097078.75,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.0%\n95% interval: -0.6% to +0.4%"
          },
          {
            "name": "com.github.auties00.smalt.video.vp8.Vp8RtEncodeBenchmark.encodeFrame size=720 speed=6 threads=1",
            "value": 7743353.388,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): +0.2%\n95% interval: -0.6% to +1.2%"
          },
          {
            "name": "com.github.auties00.smalt.video.vp9.internal.Vp9RtEncodeBenchmark.encodeFrame size=720 speed=6 threads=1",
            "value": 28291546.936,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.2%\n95% interval: -3.4% to +4.1%"
          },
          {
            "name": "com.github.auties00.smalt.video.vp9.internal.Vp9RtEncodeBenchmark.encodeFrameScalar size=720 speed=6 threads=1",
            "value": 163176470.827,
            "unit": "ns/op",
            "extra": "runner: Intel(R) Xeon(R) 6975P-C\nforks: 5\nchange against 94e871572bad (last commit at least a week old): -0.0%\n95% interval: -7.5% to +0.9%"
          }
        ]
      }
    ]
  }
}