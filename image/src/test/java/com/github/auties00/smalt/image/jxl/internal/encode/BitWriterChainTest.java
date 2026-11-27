package com.github.auties00.smalt.image.jxl.internal.encode;

import com.github.auties00.smalt.io.MediaSink;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("BitWriterChain")
class BitWriterChainTest {
    private static JxlBitWriter bytes(int... values) {
        var writer = new JxlBitWriter(4);
        for (var value : values) {
            writer.write(8, value);
        }
        return writer;
    }

    private static byte[] concat(JxlBitWriter... writers) {
        var out = new ByteArrayOutputStream();
        for (var writer : writers) {
            out.writeBytes(writer.toByteArray());
        }
        return out.toByteArray();
    }

    @Test
    @DisplayName("joins the tail and linked writers in order, the last byte zero-padded, into an array or a sink")
    void joins() {
        var chain = new BitWriterChain(16);
        chain.tail().write(12, 0xABC);
        chain.tail().zeroPadToByte();
        var head = chain.tail();
        var section = bytes(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20);
        chain.link(section);
        var empty = new JxlBitWriter(4);
        chain.link(empty);
        chain.tail().write(3, 5);
        var expected = concat(head, section, chain.tail());
        assertEquals(expected.length, chain.byteLength());
        assertArrayEquals(expected, chain.toByteArray());
        var sink = MediaSink.memory();
        chain.writeTo(sink);
        assertArrayEquals(expected, sink.toByteArray());
    }

    @Test
    @DisplayName("links every writer of another chain")
    void chains() {
        var inner = new BitWriterChain(4);
        inner.tail().write(8, 0x11);
        var section = bytes(0x22, 0x33);
        inner.link(section);
        inner.tail().write(8, 0x44);
        var outer = new BitWriterChain(4);
        outer.tail().write(16, 0x6655);
        outer.link(inner);
        assertArrayEquals(new byte[]{0x55, 0x66, 0x11, 0x22, 0x33, 0x44}, outer.toByteArray());
    }

    @Test
    @DisplayName("rejects a tail or a writer that is not byte-aligned")
    void alignment() {
        var chain = new BitWriterChain(4);
        chain.tail().write(3, 1);
        assertThrows(IllegalStateException.class, () -> chain.link(bytes(1)));
        chain.tail().zeroPadToByte();
        var partial = new JxlBitWriter(4);
        partial.write(5, 1);
        assertThrows(IllegalStateException.class, () -> chain.link(partial));
        var inner = new BitWriterChain(4);
        inner.link(bytes(0x22));
        inner.tail().write(3, 1);
        var before = chain.toByteArray();
        assertThrows(IllegalStateException.class, () -> chain.link(inner));
        assertArrayEquals(before, chain.toByteArray(), "nothing of the chain was linked");
    }
}
