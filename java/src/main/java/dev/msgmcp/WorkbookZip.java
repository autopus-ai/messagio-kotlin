package dev.msgmcp;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.Inflater;

final class WorkbookZip {
    static final Set<String> NAMES = Set.of("[Content_Types].xml","_rels/.rels","xl/workbook.xml","xl/_rels/workbook.xml.rels","xl/worksheets/sheet1.xml","xl/worksheets/sheet2.xml");
    private final byte[] bytes;
    private final ByteBuffer view;
    private WorkbookZip(byte[] bytes) { this.bytes = bytes; view = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN); }
    private int u16(int offset) { return Short.toUnsignedInt(view.getShort(offset)); }
    private long u32(int offset) { return Integer.toUnsignedLong(view.getInt(offset)); }
    private int size(int offset) { long n = u32(offset); Results.protocol(n <= 32 * 1024 * 1024); return (int)n; }
    private String name(int offset, int size) { Results.protocol(offset >= 0 && size >= 0 && offset + size <= bytes.length); return Transport.decode(Arrays.copyOfRange(bytes,offset,offset + size)); }
    static Map<String,String> parse(byte[] bytes) {
        try { return new WorkbookZip(bytes).parse(); }
        catch (Exception error) { throw MsgmcpException.protocol(); }
    }
    private Map<String,String> parse() throws java.util.zip.DataFormatException {
        Results.protocol(bytes.length >= 22 && bytes.length <= 8 * 1024 * 1024);
        int end = bytes.length - 22;
        Results.protocol(u32(end) == 0x06054b50 && u16(end+4) == 0 && u16(end+6) == 0
            && u16(end+8) == 6 && u16(end+10) == 6 && u16(end+20) == 0);
        int directory = size(end+16);
        Results.protocol(directory + size(end+12) == end);
        int at = directory, expanded = 0;
        Map<String,String> values = new HashMap<>();
        ArrayList<int[]> spans = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Results.protocol(at + 46 <= end && u32(at) == 0x02014b50);
            int flags = u16(at+8), method = u16(at+10), compressed = size(at+20), length = size(at+24);
            long crc = u32(at+16);
            int nameLength = u16(at+28), local = size(at+42), next = at + 46 + nameLength;
            Results.protocol(next <= end && u16(at+30) == 0 && u16(at+32) == 0 && u16(at+34) == 0
                && (flags & ~0x0808) == 0 && (method == 0 || method == 8));
            String name = name(at+46,nameLength);
            Results.protocol(NAMES.contains(name) && !values.containsKey(name));
            expanded += length; Results.protocol(expanded <= 32 * 1024 * 1024);
            Results.protocol(local + 30 <= directory && u32(local) == 0x04034b50 && u16(local+28) == 0
                && u16(local+6) == flags && u16(local+8) == method && name(local+30,u16(local+26)).equals(name));
            int start = local + 30 + u16(local+26), stop = start + compressed, last = stop;
            Results.protocol(stop <= directory);
            if ((flags & 8) != 0) {
                last += 16;
                Results.protocol(last <= directory && u32(local+14) == 0 && u32(local+18) == 0 && u32(local+22) == 0
                    && u32(stop) == 0x08074b50 && u32(stop+4) == crc && u32(stop+8) == compressed && u32(stop+12) == length);
            } else Results.protocol(u32(local+14) == crc && u32(local+18) == compressed && u32(local+22) == length);
            byte[] raw;
            if (method == 0) { Results.protocol(compressed == length); raw = Arrays.copyOfRange(bytes,start,stop); }
            else {
                Inflater inflater = new Inflater(true);
                try {
                    inflater.setInput(bytes,start,compressed); raw = new byte[length]; int count = 0;
                    while (!inflater.finished() && count < length) {
                        int added = inflater.inflate(raw,count,length-count); if (added == 0) break; count += added;
                    }
                    Results.protocol(count == length && inflater.finished() && inflater.getBytesRead() == compressed);
                } finally { inflater.end(); }
            }
            CRC32 check = new CRC32(); check.update(raw); Results.protocol(check.getValue() == crc);
            values.put(name,Transport.decode(raw)); spans.add(new int[]{local,last}); at = next;
        }
        Results.protocol(at == end); spans.sort(java.util.Comparator.comparingInt(a -> a[0])); int cursor = 0;
        for (int[] span : spans) { Results.protocol(span[0] == cursor); cursor = span[1]; }
        Results.protocol(cursor == directory); return Map.copyOf(values);
    }
}
