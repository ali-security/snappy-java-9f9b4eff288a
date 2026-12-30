package org.xerial.snappy;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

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
}
