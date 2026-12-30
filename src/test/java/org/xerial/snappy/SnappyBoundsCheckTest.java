package org.xerial.snappy;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

import org.junit.Test;

/**
 * Regression tests for buffer bounds checks before calling native code.
 */
public class SnappyBoundsCheckTest
{
    @Test(expected = IllegalArgumentException.class)
    public void arrayCopyOutOfRange()
            throws Exception
    {
        Snappy.arrayCopy(new int[4], 0, 17, new byte[100], 0);
    }

    // https://github.com/xerial/snappy-java/issues/513
    @Test(expected = IllegalArgumentException.class)
    public void outputStreamRawWriteOutOfRange()
            throws Exception
    {
        SnappyOutputStream out = new SnappyOutputStream(new ByteArrayOutputStream());
        out.rawWrite(new int[4], 0, 1024);
    }

    @Test(expected = IndexOutOfBoundsException.class)
    public void outputStreamWriteTypedArrayOutOfRange()
            throws Exception
    {
        SnappyOutputStream out = new SnappyOutputStream(new ByteArrayOutputStream());
        out.write(new long[4], 2, 3);
    }

    @Test(expected = SnappyError.class)
    public void elementRangeWithOverflowingByteSize()
    {
        // a long[] range whose byte offset overflows int; called directly to avoid allocating a 2GB array
        int length = Integer.MAX_VALUE / 8 + 2;
        Snappy.checkElementRange(length, length - 1, 1, 8);
    }

    @Test(expected = IndexOutOfBoundsException.class)
    public void outputStreamWriteBytesOutOfRange()
            throws Exception
    {
        SnappyOutputStream out = new SnappyOutputStream(new ByteArrayOutputStream());
        out.write(new byte[10], 5, 10);
    }

    @Test(expected = IndexOutOfBoundsException.class)
    public void inputStreamReadTypedArrayOutOfRange()
            throws Exception
    {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        SnappyOutputStream out = new SnappyOutputStream(compressed);
        out.write(new int[100]);
        out.close();
        SnappyInputStream in = new SnappyInputStream(new ByteArrayInputStream(compressed.toByteArray()));
        in.read(new int[10], 5, 10);
    }

    @Test(expected = IllegalArgumentException.class)
    public void inputStreamRawReadOutOfRange()
            throws Exception
    {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        SnappyOutputStream out = new SnappyOutputStream(compressed);
        out.write(new int[100]);
        out.close();
        SnappyInputStream in = new SnappyInputStream(new ByteArrayInputStream(compressed.toByteArray()));
        in.rawRead(new int[10], 0, 400);
    }

    @Test(expected = IndexOutOfBoundsException.class)
    public void outputStreamWriteTypedArrayWithWrappingByteOffset()
            throws Exception
    {
        // off * 8 wraps around to 0, which would otherwise pass the byte range check
        SnappyOutputStream out = new SnappyOutputStream(new ByteArrayOutputStream());
        out.write(new long[4], 0x20000000, 1);
    }

    @Test(expected = IndexOutOfBoundsException.class)
    public void inputStreamReadTypedArrayWithWrappingByteOffset()
            throws Exception
    {
        // off * 8 wraps around to 0, which would otherwise pass the byte range check
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        SnappyOutputStream out = new SnappyOutputStream(compressed);
        out.write(new long[100]);
        out.close();
        SnappyInputStream in = new SnappyInputStream(new ByteArrayInputStream(compressed.toByteArray()));
        in.read(new long[4], 0x20000000, 1);
    }

    private static void writeChunk(ByteArrayOutputStream out, int flag, byte[] body)
    {
        out.write(flag);
        out.write(body.length & 0xFF);
        out.write((body.length >>> 8) & 0xFF);
        out.write((body.length >>> 16) & 0xFF);
        out.write(body, 0, body.length);
    }

    // GHSA-c73m-r934-8qvg: a failed buffer allocation must not lead to releasing the same buffer twice
    @Test
    public void framedStreamDoesNotReleaseBuffersTwiceWhenAllocationFails()
            throws Exception
    {
        final java.util.IdentityHashMap<Object, Boolean> released = new java.util.IdentityHashMap<Object, Boolean>();
        org.xerial.snappy.pool.BufferPool pool = new org.xerial.snappy.pool.BufferPool()
        {
            @Override
            public byte[] allocateArray(int size)
            {
                return new byte[size];
            }

            @Override
            public void releaseArray(byte[] buffer)
            {
                assertNull("array released twice", released.put(buffer, Boolean.TRUE));
            }

            @Override
            public ByteBuffer allocateDirect(int size)
            {
                if (size > 1024 * 1024) {
                    throw new OutOfMemoryError("simulated");
                }
                return ByteBuffer.allocateDirect(size);
            }

            @Override
            public void releaseDirect(ByteBuffer buffer)
            {
                assertNull("direct buffer released twice", released.put(buffer, Boolean.TRUE));
            }
        };

        // a valid frame whose uncompressed size (2 MiB) exceeds the initial buffers
        byte[] compressed = Snappy.compress(new byte[2 * 1024 * 1024]);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(new byte[4]);
        body.write(compressed);
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        stream.write(SnappyFramed.HEADER_BYTES);
        writeChunk(stream, 0x00, body.toByteArray());

        SnappyFramedInputStream in = new SnappyFramedInputStream(
                java.nio.channels.Channels.newChannel(new ByteArrayInputStream(stream.toByteArray())), false, pool);
        try {
            in.read();
            fail("expected OutOfMemoryError");
        }
        catch (OutOfMemoryError e) {
            // expected
        }
        finally {
            in.close();
        }
    }

    // GHSA-c73m-r934-8qvg: a frame larger than the input buffer reallocates all buffers; a failed allocation there
    // must not lead to releasing the same buffer twice either
    @Test
    public void framedStreamDoesNotReleaseBuffersTwiceWhenFrameBufferAllocationFails()
            throws Exception
    {
        final java.util.IdentityHashMap<Object, Boolean> released = new java.util.IdentityHashMap<Object, Boolean>();
        org.xerial.snappy.pool.BufferPool pool = new org.xerial.snappy.pool.BufferPool()
        {
            @Override
            public byte[] allocateArray(int size)
            {
                return new byte[size];
            }

            @Override
            public void releaseArray(byte[] buffer)
            {
                assertNull("array released twice", released.put(buffer, Boolean.TRUE));
            }

            @Override
            public ByteBuffer allocateDirect(int size)
            {
                if (size > 1024 * 1024) {
                    throw new OutOfMemoryError("simulated");
                }
                return ByteBuffer.allocateDirect(size);
            }

            @Override
            public void releaseDirect(ByteBuffer buffer)
            {
                assertNull("direct buffer released twice", released.put(buffer, Boolean.TRUE));
            }
        };

        // an uncompressed frame header declaring a 2 MiB frame, which exceeds the initial input buffer
        int frameLength = 2 * 1024 * 1024;
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        stream.write(SnappyFramed.HEADER_BYTES);
        stream.write(0x01);
        stream.write(frameLength & 0xFF);
        stream.write((frameLength >>> 8) & 0xFF);
        stream.write((frameLength >>> 16) & 0xFF);
        stream.write(new byte[16]);

        SnappyFramedInputStream in = new SnappyFramedInputStream(
                java.nio.channels.Channels.newChannel(new ByteArrayInputStream(stream.toByteArray())), false, pool);
        try {
            in.read();
            fail("expected OutOfMemoryError");
        }
        catch (OutOfMemoryError e) {
            // expected
        }
        finally {
            in.close();
        }
    }
}
