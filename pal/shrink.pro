# Shrinks smalt-core and smalt-image to what PlayerAnimationLibrary reaches: the members below, which are the ones its
# classes and its tests reference, and everything those members use. Nothing is renamed here and nothing is optimized,
# so a method that stays has the instructions it has in the two jars; pom.xml renames the packages afterwards.
#
# File names are relative to this directory; pom.xml copies the two jars to target/full before it runs ProGuard, and
# unpacks target/shrunk.jar into the classes of the artifact after it.

-injars target/full/smalt-core.jar(!module-info.class,!META-INF/**)
-injars target/full/smalt-image.jar(!module-info.class,!META-INF/**)
-outjars target/shrunk.jar

# the modules of the JDK the two jars require
-libraryjars <java.home>/jmods/java.base.jmod(!**.jar;!module-info.class)
-libraryjars <java.home>/jmods/java.net.http.jmod(!**.jar;!module-info.class)
-libraryjars <java.home>/jmods/java.management.jmod(!**.jar;!module-info.class)
-libraryjars <java.home>/jmods/jdk.management.jmod(!**.jar;!module-info.class)
-libraryjars <java.home>/jmods/jdk.incubator.vector.jmod(!**.jar;!module-info.class)

-dontobfuscate
-dontoptimize
-keepattributes *
# the access methods of a VarHandle take the descriptor of each call site, which is not a member of the class
-dontwarn java.lang.invoke.VarHandle

# what the JDK finds by name in an enum: EnumSet, EnumMap and Enum.valueOf call these through reflection
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# the fields the task pool reaches through VarHandles it looks up by name
-keepclassmembers class com.github.auties00.smalt.internal.task.ParallelBands$Batch {
    int next;
    int remaining;
    int finished;
    com.github.auties00.smalt.internal.task.ParallelBands$Failure failures;
}
-keepclassmembers class com.github.auties00.smalt.internal.task.ParallelBands$Pending {
    int state;
}

# errors and limits
-keep class com.github.auties00.smalt.MediaException { public protected *; }
-keep class com.github.auties00.smalt.MediaException$* { public protected *; }
-keep class com.github.auties00.smalt.MediaLimits { public *; }
-keep class com.github.auties00.smalt.MediaLimits$Builder { public *; }
-keep class com.github.auties00.smalt.MediaRuntime {
    public static boolean isVectorized();
    public static int vectorBits();
    public static int parallelism();
}

# sources, sinks and pixels
-keep class com.github.auties00.smalt.io.MediaSource {
    public static com.github.auties00.smalt.io.MediaSource of(byte[]);
    public static com.github.auties00.smalt.io.MediaSource of(java.nio.ByteBuffer);
    public static com.github.auties00.smalt.io.MediaSource of(java.lang.foreign.MemorySegment);
    public static com.github.auties00.smalt.io.MediaSource of(java.io.InputStream, long,
        com.github.auties00.smalt.io.StreamSourceOptions);
    public int read(long, byte[], int, int);
    public java.lang.foreign.MemorySegment readAll(com.github.auties00.smalt.MediaLimits, boolean);
    public void close();
}
-keep class com.github.auties00.smalt.io.StreamSourceOptions {
    public static com.github.auties00.smalt.io.StreamSourceOptions memoryOnly();
}
-keep class com.github.auties00.smalt.io.MediaSink {
    public static com.github.auties00.smalt.io.MediaSink of(java.io.OutputStream);
    public void close();
}
-keep class com.github.auties00.smalt.image.DecodedPixels { public *; }
-keep class com.github.auties00.smalt.image.ImageInfo { public *; }
-keep class com.github.auties00.smalt.image.PixelTarget { public *; }
-keep class com.github.auties00.smalt.image.ImageDecoderOptions { public *; }
-keep class com.github.auties00.smalt.image.ImageDecoderOptions$Builder { public *; }
-keep class com.github.auties00.smalt.image.ImageFormat {
    public static final com.github.auties00.smalt.image.ImageFormat JXL;
    public static final com.github.auties00.smalt.image.ImageFormat PNG;
    public static final int DETECTION_LENGTH;
    public static java.util.Optional detect(byte[], int);
}

# JPEG XL and PNG
-keep class com.github.auties00.smalt.image.jxl.JxlDecoder {
    public static com.github.auties00.smalt.image.DecodedPixels decodeInto(com.github.auties00.smalt.io.MediaSource,
        com.github.auties00.smalt.image.ImageDecoderOptions, com.github.auties00.smalt.image.PixelTarget);
    public static com.github.auties00.smalt.image.ImageInfo probe(com.github.auties00.smalt.io.MediaSource);
}
-keep class com.github.auties00.smalt.image.jxl.JxlEncoder {
    public static void encode(java.lang.foreign.MemorySegment, int, int, boolean,
        com.github.auties00.smalt.image.jxl.JxlEncoderOptions, com.github.auties00.smalt.io.MediaSink);
}
-keep class com.github.auties00.smalt.image.jxl.JxlEncoderOptions { public *; }
-keep class com.github.auties00.smalt.image.jxl.JxlEncoderOptions$Builder { public *; }
-keep class com.github.auties00.smalt.image.png.PngDecoder {
    public static com.github.auties00.smalt.image.DecodedPixels decodeInto(com.github.auties00.smalt.io.MediaSource,
        com.github.auties00.smalt.image.ImageDecoderOptions, com.github.auties00.smalt.image.PixelTarget);
}
-keep class com.github.auties00.smalt.image.png.PngEncoder {
    public static void encode(java.lang.foreign.MemorySegment, int, int, boolean,
        com.github.auties00.smalt.image.png.PngEncoderOptions, com.github.auties00.smalt.io.MediaSink);
}
-keep class com.github.auties00.smalt.image.png.PngEncoderOptions {
    public static com.github.auties00.smalt.image.png.PngEncoderOptions defaults();
}

# what only the tests of PlayerAnimationLibrary call
-keep class com.github.auties00.smalt.io.StreamSourceOptions {
    public static final long DEFAULT_MEMORY_BUDGET;
}
-keep class com.github.auties00.smalt.image.RgbaPicture {
    public static com.github.auties00.smalt.image.RgbaPicture of(int, int, int, byte[], boolean);
}
-keep class com.github.auties00.smalt.image.jxl.JxlEncoder {
    public static byte[] encode(com.github.auties00.smalt.image.Picture,
        com.github.auties00.smalt.image.jxl.JxlEncoderOptions);
}
-keep class com.github.auties00.smalt.image.jxl.JxlAnimationEncoder {
    public <init>(int, int, com.github.auties00.smalt.image.jxl.JxlEncoderOptions);
    public void addFrame(com.github.auties00.smalt.image.Picture, java.time.Duration);
    public byte[] finish();
}
-keep class com.github.auties00.smalt.image.png.PngEncoder {
    public static byte[] encode(com.github.auties00.smalt.image.Picture);
}
