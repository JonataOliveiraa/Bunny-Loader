/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.qyntrax.unzstd;

/**
 * Pure-Java little-endian byte-array access for Android API 24+.
 * Vendored from unzstd 0.1.0 (Apache-2.0, headers retained); the upstream
 * VarHandle version needs API 26, so multi-byte reads/writes are manual.
 * Addresses are plain array indices (Util.ARRAY_BYTE_BASE_OFFSET is 0).
 */
final class SafeAccess {
    private SafeAccess() {
    }

    static byte getByte(Object base, long index) {
        return ((byte[]) base)[(int) index];
    }

    static short getShort(Object base, long index) {
        byte[] data = (byte[]) base;
        int i = (int) index;
        return (short) ((data[i] & 0xFF) | ((data[i + 1] & 0xFF) << 8));
    }

    static int getInt(Object base, long index) {
        byte[] data = (byte[]) base;
        int i = (int) index;
        return (data[i] & 0xFF)
                | ((data[i + 1] & 0xFF) << 8)
                | ((data[i + 2] & 0xFF) << 16)
                | ((data[i + 3] & 0xFF) << 24);
    }

    static long getLong(Object base, long index) {
        byte[] data = (byte[]) base;
        int i = (int) index;
        return (data[i] & 0xFFL)
                | ((data[i + 1] & 0xFFL) << 8)
                | ((data[i + 2] & 0xFFL) << 16)
                | ((data[i + 3] & 0xFFL) << 24)
                | ((data[i + 4] & 0xFFL) << 32)
                | ((data[i + 5] & 0xFFL) << 40)
                | ((data[i + 6] & 0xFFL) << 48)
                | ((data[i + 7] & 0xFFL) << 56);
    }

    static void putByte(Object base, long index, byte value) {
        ((byte[]) base)[(int) index] = value;
    }

    static void putShort(Object base, long index, short value) {
        byte[] data = (byte[]) base;
        int i = (int) index;
        data[i] = (byte) value;
        data[i + 1] = (byte) (value >>> 8);
    }

    static void putInt(Object base, long index, int value) {
        byte[] data = (byte[]) base;
        int i = (int) index;
        data[i] = (byte) value;
        data[i + 1] = (byte) (value >>> 8);
        data[i + 2] = (byte) (value >>> 16);
        data[i + 3] = (byte) (value >>> 24);
    }

    static void putLong(Object base, long index, long value) {
        byte[] data = (byte[]) base;
        int i = (int) index;
        data[i] = (byte) value;
        data[i + 1] = (byte) (value >>> 8);
        data[i + 2] = (byte) (value >>> 16);
        data[i + 3] = (byte) (value >>> 24);
        data[i + 4] = (byte) (value >>> 32);
        data[i + 5] = (byte) (value >>> 40);
        data[i + 6] = (byte) (value >>> 48);
        data[i + 7] = (byte) (value >>> 56);
    }

    static void copyMemory(Object srcBase, long srcOffset, Object destBase, long destOffset, long size) {
        System.arraycopy(srcBase, (int) srcOffset, destBase, (int) destOffset, (int) size);
    }
}
