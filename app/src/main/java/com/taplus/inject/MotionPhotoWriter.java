package com.taplus.inject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Package the encoded photograph and movie without re-encoding either resource. */
public final class MotionPhotoWriter {
    private MotionPhotoWriter() { }

    public static void write(File photo, File movie, OutputStream output) throws IOException {
        ImageFormat format = ImageFormat.read(photo);
        if (format == null || format.animated) throw new IOException("Missing primary photograph");
        String videoMime;
        try (RandomAccessFile in = new RandomAccessFile(movie, "r")) {
            if (in.length() < 24) throw new IOException("Missing paired movie");
            in.seek(4);
            if (in.readInt() != 0x66747970) throw new IOException("Invalid paired movie");
            videoMime = in.readInt() == 0x71742020 ? "video/quicktime" : "video/mp4";
        }
        boolean jpeg = "jpg".equals(format.extension);
        if (!jpeg && !"heic".equals(format.extension) && !"heif".equals(format.extension)
                && !"avif".equals(format.extension)) throw new IOException("Unsupported primary photograph");
        String imageMime = jpeg ? "image/jpeg" : "image/" + format.extension;
        byte[] xmp = xmp(imageMime, videoMime, movie.length(), jpeg ? 0 : 8);
        try (RandomAccessFile image = new RandomAccessFile(photo, "r")) {
            if (jpeg) writeJpeg(image, xmp, output);
            else writeHeif(image, xmp, output);
        }
        if (!jpeg) {
            DataOutputStream header = new DataOutputStream(output);
            header.writeInt(Math.toIntExact(movie.length() + 8));
            header.writeBytes("mpvd");
        }
        try (RandomAccessFile in = new RandomAccessFile(movie, "r")) { copy(in, 0, in.length(), output); }
    }

    private static byte[] xmp(String imageMime, String videoMime, long length, int padding) {
        return ("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">"
                + "<rdf:Description rdf:about=\"\" xmlns:GCamera=\"http://ns.google.com/photos/1.0/camera/\""
                + " xmlns:Container=\"http://ns.google.com/photos/1.0/container/\" xmlns:Item=\"http://ns.google.com/photos/1.0/container/item/\""
                + " GCamera:MotionPhoto=\"1\" GCamera:MotionPhotoVersion=\"1\" GCamera:MotionPhotoPresentationTimestampUs=\"-1\""
                + " GCamera:MicroVideo=\"1\" GCamera:MicroVideoVersion=\"1\" GCamera:MicroVideoOffset=\"" + length + "\""
                + " GCamera:MicroVideoPresentationTimestampUs=\"-1\">"
                + "<Container:Directory><rdf:Seq><rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Mime=\"" + imageMime
                + "\" Item:Semantic=\"Primary\" Item:Length=\"0\" Item:Padding=\"" + padding + "\"/></rdf:li>"
                + "<rdf:li rdf:parseType=\"Resource\"><Container:Item Item:Mime=\"" + videoMime
                + "\" Item:Semantic=\"MotionPhoto\" Item:Length=\"" + length + "\"/></rdf:li>"
                + "</rdf:Seq></Container:Directory></rdf:Description></rdf:RDF></x:xmpmeta>").getBytes(StandardCharsets.UTF_8);
    }

    private static void writeJpeg(RandomAccessFile in, byte[] xmp, OutputStream output) throws IOException {
        DataOutputStream out = new DataOutputStream(output);
        if (in.readUnsignedShort() != 0xffd8) throw new IOException("Invalid JPEG");
        byte[] namespace = "http://ns.adobe.com/xap/1.0/\0".getBytes(StandardCharsets.US_ASCII);
        byte[] exif = null;
        out.writeShort(0xffd8);
        // Replace XMP and update EXIF before the encoded scan; preserve other metadata.
        while (in.getFilePointer() < in.length()) {
            long start = in.getFilePointer();
            if (in.readUnsignedByte() != 0xff) throw new IOException("Invalid JPEG marker");
            int marker;
            do { marker = in.readUnsignedByte(); } while (marker == 0xff);
            if (marker == 0xda || marker == 0xd9) {
                byte[] liveExif = liveExif(exif);
                out.writeShort(0xffe1); out.writeShort(liveExif.length + 2); out.write(liveExif);
                out.writeShort(0xffe1); out.writeShort(2 + namespace.length + xmp.length);
                out.write(namespace); out.write(xmp);
                copy(in, start, in.length() - start, out);
                return;
            }
            if (marker == 1 || (marker >= 0xd0 && marker <= 0xd7)) { copy(in, start, in.getFilePointer() - start, out); continue; }
            int size = in.readUnsignedShort();
            long body = in.getFilePointer(), end = body + size - 2;
            if (size < 2 || end > in.length()) throw new IOException("Invalid JPEG segment");
            boolean oldXmp = false, oldExif = false;
            if (marker == 0xe1) {
                byte[] prefix = new byte[Math.min(size - 2, namespace.length)]; in.readFully(prefix);
                oldXmp = java.util.Arrays.equals(prefix, namespace);
                oldExif = prefix.length >= 6 && new String(prefix, 0, 6, StandardCharsets.US_ASCII).equals("Exif\0\0");
                if (oldExif) {
                    if (exif != null) throw new IOException("Duplicate JPEG EXIF");
                    exif = new byte[size - 2]; in.seek(body); in.readFully(exif);
                }
            }
            if (!oldXmp && !oldExif) copy(in, start, end - start, out);
            in.seek(end);
        }
        throw new IOException("Incomplete JPEG");
    }

    /** Xiaomi's type scanner requires the native EXIF motion flag as well as XMP. */
    private static byte[] liveExif(byte[] data) throws IOException {
        if (data == null) {
            data = new byte[20];
            ByteBuffer.wrap(data).put("Exif\0\0".getBytes(StandardCharsets.US_ASCII))
                    .putShort((short)0x4d4d).putShort((short)42).putInt(8).putShort((short)0).putInt(0);
        }
        if (data.length < 14) throw new IOException("Invalid EXIF header");
        ByteBuffer original = ByteBuffer.wrap(data);
        int endian = original.getShort(6) & 65535;
        if (endian != 0x4949 && endian != 0x4d4d) throw new IOException("Invalid EXIF byte order");
        original.order(endian == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        if (original.getShort(8) != 42) throw new IOException("Invalid EXIF TIFF");
        int root = 6 + original.getInt(10), rootCount = ifdCount(original, root);
        int pointer = -1, sub = 0, subCount = 0;
        for (int i = 0; i < rootCount; i++) {
            int entry = root + 2 + i * 12;
            if ((original.getShort(entry) & 65535) != 0x8769) continue;
            if (original.getShort(entry + 2) != 4 || original.getInt(entry + 4) != 1) throw new IOException("Invalid EXIF directory pointer");
            pointer = entry + 8;
            if (original.getInt(pointer) != 0) { sub = 6 + original.getInt(pointer); subCount = ifdCount(original, sub); }
            break;
        }
        for (int i = 0; i < subCount; i++) {
            int entry = sub + 2 + i * 12;
            if ((original.getShort(entry) & 65535) == 0x9a01) {
                byte[] result = data.clone();
                putMotionFlag(ByteBuffer.wrap(result).order(original.order()), entry);
                return result;
            }
        }
        int newRoot = data.length, newSub = newRoot + (pointer < 0 ? 6 + (rootCount + 1) * 12 : 0);
        int length = newSub + 6 + (subCount + 1) * 12;
        if (length > 65533) throw new IOException("EXIF motion flag exceeds JPEG segment");
        byte[] result = java.util.Arrays.copyOf(data, length);
        ByteBuffer updated = ByteBuffer.wrap(result).order(original.order());
        // Append replacement IFDs so existing values and thumbnail offsets stay valid.
        if (pointer < 0) {
            updated.putInt(10, newRoot - 6);
            updated.position(newRoot);
            updated.putShort((short)(rootCount + 1)).put(data, root + 2, rootCount * 12);
            updated.putShort((short)0x8769).putShort((short)4).putInt(1).putInt(newSub - 6);
            updated.putInt(original.getInt(root + 2 + rootCount * 12));
        } else updated.putInt(pointer, newSub - 6);
        updated.position(newSub);
        updated.putShort((short)(subCount + 1));
        if (subCount > 0) updated.put(data, sub + 2, subCount * 12);
        int flag = updated.position();
        putMotionFlag(updated, flag);
        updated.putInt(flag + 12, sub == 0 ? 0 : original.getInt(sub + 2 + subCount * 12));
        return result;
    }

    private static int ifdCount(ByteBuffer data, int offset) throws IOException {
        if (offset < 6 || offset > data.limit() - 6) throw new IOException("Invalid EXIF directory");
        int count = data.getShort(offset) & 65535;
        if (count > (data.limit() - offset - 6) / 12) throw new IOException("Incomplete EXIF directory");
        return count;
    }

    private static void putMotionFlag(ByteBuffer data, int offset) {
        data.position(offset);
        data.putShort((short)0x9a01).putShort((short)1).putInt(1).put((byte)1).put(new byte[3]);
    }

    private static void writeHeif(RandomAccessFile in, byte[] xmp, OutputStream output) throws IOException {
        List<long[]> boxes = new ArrayList<>();
        byte[] meta = null;
        for (long pos = 0; pos + 8 <= in.length();) {
            in.seek(pos);
            long size = in.readInt() & 0xffffffffL;
            int type = in.readInt();
            int header = 8;
            if (size == 1) { size = in.readLong(); header = 16; }
            else if (size == 0) size = in.length() - pos;
            if (size < header || size > in.length() - pos) throw new IOException("Invalid HEIF box");
            boxes.add(new long[] {pos, size, type, header});
            if (type == 0x6d657461) {
                if (meta != null) throw new IOException("Duplicate HEIF metadata");
                meta = new byte[Math.toIntExact(size - header)]; in.readFully(meta);
            }
            pos += size;
            if (pos == in.length()) break;
        }
        if (meta == null || boxes.isEmpty()) throw new IOException("Missing HEIF metadata");
        long[] tail = boxes.get(boxes.size() - 1);
        if (tail[0] + tail[1] != in.length()) throw new IOException("Incomplete HEIF box");
        byte[] updated = heifMeta(meta, 0, xmp.length);
        updated = heifMeta(meta, in.length() + updated.length + 8, xmp.length);
        DataOutputStream out = new DataOutputStream(output);
        // Preserve every original extent's absolute position. The new file-level metadata
        // replaces the old meta box, whose bytes remain in place as a same-sized free box.
        for (long[] box : boxes) {
            long size = box[1];
            int type = (int) box[2] == 0x6d657461 ? 0x66726565 : (int) box[2];
            if (box[3] == 16) { out.writeInt(1); out.writeInt(type); out.writeLong(size); }
            else { out.writeInt(Math.toIntExact(size)); out.writeInt(type); }
            copy(in, box[0] + box[3], size - box[3], out);
        }
        out.write(updated);
        out.writeInt(xmp.length + 8); out.writeBytes("mdat"); out.write(xmp);
    }

    private static byte[] heifMeta(byte[] meta, long offset, int length) throws IOException {
        List<Box> children = boxes(meta, 4);
        Box info = find(children, "iinf"), locations = find(children, "iloc"), primary = find(children, "pitm");
        DataInputStream ids = input(info.data);
        int infoVersion = ids.readInt();
        long count = (infoVersion >>> 24) == 0 ? ids.readUnsignedShort() : ids.readInt() & 0xffffffffL;
        List<Box> entries = boxes(info.data, (infoVersion >>> 24) == 0 ? 6 : 8);
        if (entries.size() != count) throw new IOException("Invalid HEIF item count");
        long maxId = 0;
        for (Box entry : entries) {
            DataInputStream item = input(entry.data);
            int version = item.readInt() >>> 24;
            maxId = Math.max(maxId, version < 3 ? item.readUnsignedShort() : item.readInt() & 0xffffffffL);
        }
        long id = maxId + 1;
        if (id > 65535) throw new IOException("HEIF item identifiers exhausted");
        ByteArrayOutputStream infoBytes = new ByteArrayOutputStream();
        DataOutputStream infoOut = new DataOutputStream(infoBytes);
        infoOut.writeInt(infoVersion);
        if ((infoVersion >>> 24) == 0) infoOut.writeShort(Math.toIntExact(count + 1)); else infoOut.writeInt(Math.toIntExact(count + 1));
        for (Box entry : entries) infoOut.write(entry.bytes());
        ByteArrayOutputStream itemBytes = new ByteArrayOutputStream();
        DataOutputStream itemOut = new DataOutputStream(itemBytes);
        itemOut.writeInt(2 << 24); itemOut.writeShort((int)id); itemOut.writeShort(0); itemOut.writeBytes("mime");
        itemOut.writeBytes("XMP\0application/rdf+xml\0\0");
        infoOut.write(new Box("infe", itemBytes.toByteArray()).bytes());
        info.data = infoBytes.toByteArray();
        locations.data = locations(locations.data, id, offset, length);
        DataInputStream pitm = input(primary.data);
        int primaryVersion = pitm.readInt() >>> 24;
        long primaryId = primaryVersion == 0 ? pitm.readUnsignedShort() : pitm.readInt() & 0xffffffffL;
        Box references = null;
        for (Box child : children) if ("iref".equals(child.type)) references = child;
        int referenceVersion = references == null ? 0 : input(references.data).readInt() >>> 24;
        ByteArrayOutputStream referenceBytes = new ByteArrayOutputStream();
        DataOutputStream refOut = new DataOutputStream(referenceBytes);
        if (references == null) refOut.writeInt(0); else refOut.write(references.data);
        ByteArrayOutputStream description = new ByteArrayOutputStream();
        DataOutputStream descOut = new DataOutputStream(description);
        if (referenceVersion == 0) descOut.writeShort((int)id); else descOut.writeInt((int)id);
        descOut.writeShort(1);
        if (referenceVersion == 0) descOut.writeShort((int)primaryId); else descOut.writeInt((int)primaryId);
        refOut.write(new Box("cdsc", description.toByteArray()).bytes());
        if (references == null) children.add(new Box("iref", referenceBytes.toByteArray())); else references.data = referenceBytes.toByteArray();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(meta, 0, 4);
        for (Box child : children) body.write(child.bytes());
        return new Box("meta", body.toByteArray()).bytes();
    }

    private static byte[] locations(byte[] data, long id, long offset, int length) throws IOException {
        DataInputStream in = input(data);
        int full = in.readInt(), version = full >>> 24;
        if (version > 2) throw new IOException("Unsupported HEIF item locations");
        int sizes = in.readUnsignedByte(), other = in.readUnsignedByte();
        int offsetSize = sizes >>> 4, lengthSize = sizes & 15, baseSize = other >>> 4;
        int indexSize = version == 0 ? 0 : other & 15;
        long count = version < 2 ? in.readUnsignedShort() : in.readInt() & 0xffffffffL;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(full); out.writeByte(0x88); out.writeByte(0x80 | (indexSize > 0 ? 8 : 0));
        if (version < 2) out.writeShort(Math.toIntExact(count + 1)); else out.writeInt(Math.toIntExact(count + 1));
        for (long n = 0; n < count; n++) {
            if (version < 2) out.writeShort(in.readUnsignedShort()); else out.writeInt(in.readInt());
            if (version > 0) out.writeShort(in.readUnsignedShort());
            out.writeShort(in.readUnsignedShort());
            out.writeLong(unsigned(in, baseSize));
            int extents = in.readUnsignedShort(); out.writeShort(extents);
            for (int e = 0; e < extents; e++) {
                if (indexSize > 0) out.writeLong(unsigned(in, indexSize));
                out.writeLong(unsigned(in, offsetSize)); out.writeLong(unsigned(in, lengthSize));
            }
        }
        if (in.available() != 0) throw new IOException("Invalid HEIF item locations");
        if (version < 2) out.writeShort((int)id); else out.writeInt((int)id);
        if (version > 0) out.writeShort(0);
        out.writeShort(0); out.writeLong(0); out.writeShort(1);
        if (indexSize > 0) out.writeLong(0);
        out.writeLong(offset); out.writeLong(length);
        return bytes.toByteArray();
    }

    private static long unsigned(DataInputStream in, int size) throws IOException {
        if (size > 8) throw new IOException("Invalid HEIF integer");
        long value = 0;
        for (int i = 0; i < size; i++) value = (value << 8) | in.readUnsignedByte();
        if (value < 0) throw new IOException("HEIF extent exceeds file range");
        return value;
    }

    private static List<Box> boxes(byte[] bytes, int start) throws IOException {
        DataInputStream in = input(bytes); in.skipBytes(start);
        List<Box> result = new ArrayList<>();
        while (in.available() > 0) {
            long size = in.readInt() & 0xffffffffL;
            byte[] type = new byte[4]; in.readFully(type);
            int header = 8;
            if (size == 1) { size = in.readLong(); header = 16; }
            else if (size == 0) size = in.available() + 8L;
            if (size < header || size - header > in.available()) throw new IOException("Invalid HEIF metadata box");
            byte[] data = new byte[Math.toIntExact(size - header)]; in.readFully(data);
            result.add(new Box(new String(type, StandardCharsets.US_ASCII), data));
        }
        return result;
    }

    private static Box find(List<Box> boxes, String type) throws IOException {
        for (Box box : boxes) if (type.equals(box.type)) return box;
        throw new IOException("Missing HEIF " + type);
    }

    private static DataInputStream input(byte[] bytes) { return new DataInputStream(new ByteArrayInputStream(bytes)); }

    private static final class Box {
        final String type;
        byte[] data;
        Box(String type, byte[] data) { this.type = type; this.data = data; }
        byte[] bytes() throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(data.length + 8); out.writeBytes(type); out.write(data);
            return bytes.toByteArray();
        }
    }

    private static void copy(RandomAccessFile in, long offset, long length, OutputStream out) throws IOException {
        in.seek(offset);
        byte[] buffer = new byte[8192];
        while (length > 0) {
            int count = in.read(buffer, 0, (int)Math.min(buffer.length, length));
            if (count < 0) throw new java.io.EOFException("Incomplete paired media");
            out.write(buffer, 0, count); length -= count;
        }
    }
}
