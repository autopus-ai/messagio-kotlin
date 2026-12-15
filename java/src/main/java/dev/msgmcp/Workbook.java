package dev.msgmcp;

import java.io.ByteArrayInputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;

final class Workbook {
    private static final List<String> MESSAGE_COLUMNS = List.of("message_id","created_at_utc","resolved_type","state","mode","recipient_mask","title_bytes","body_bytes","media_count");
    static void validate(byte[] bytes, boolean wallet, Models.MessageFilter query, Transport transport) {
        try {
            Map<String,String> parts = WorkbookZip.parse(bytes);
            parts.values().forEach(transport::rejectCredential);
            WorkbookManifest.PARTS.forEach((name,xml) -> Results.protocol(parts.get(name).equals(wallet && name.equals("xl/workbook.xml") ? xml.replace("name=\"Messages\"","name=\"Ledger\"") : xml)));
            List<List<String>> rows = rows(parts.get("xl/worksheets/sheet1.xml"),wallet ? 4 : 9,10001);
            List<List<String>> metadata = rows(parts.get("xl/worksheets/sheet2.xml"),2,wallet ? 5 : 7);
            Results.protocol(!rows.isEmpty());
            rows.forEach(row -> row.forEach(transport::rejectCredential));
            metadata.forEach(row -> row.forEach(transport::rejectCredential));
            if (wallet) wallet(rows,metadata,query); else messages(rows,metadata,query);
        } catch (Exception error) { throw MsgmcpException.protocol(); }
    }
    private static List<List<String>> rows(String xml, int columns, int maximum) throws Exception {
        String prefix = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>";
        String suffix = "</sheetData></worksheet>";
        Results.protocol(xml.startsWith(prefix) && xml.endsWith(suffix));
        String body = xml.substring(prefix.length(),xml.length()-suffix.length()); int at = 0;
        List<List<String>> rows = new ArrayList<>();
        while (at < body.length()) {
            Results.protocol(rows.size() < maximum); int n = rows.size()+1;
            String start = "<row r=\"" + n + "\">"; Results.protocol(body.startsWith(start,at)); at += start.length();
            List<String> values = new ArrayList<>();
            for (int col = 0; col < columns; col++) {
                String cell = "<c r=\"" + (char)('A'+col) + n + "\" t=\"inlineStr\"><is><t xml:space=\"preserve\">";
                Results.protocol(body.startsWith(cell,at)); at += cell.length();
                int end = body.indexOf("</t></is></c>",at); Results.protocol(end >= at);
                String raw = body.substring(at,end); Results.protocol(!raw.contains("<"));
                values.add(text(raw)); at = end + "</t></is></c>".length();
            }
            Results.protocol(body.startsWith("</row>",at)); at += "</row>".length(); rows.add(List.copyOf(values));
        }
        return List.copyOf(rows);
    }
    private static String text(String raw) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD,"");
        factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
        var builder = factory.newDocumentBuilder(); builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler());
        return builder.parse(new ByteArrayInputStream(("<t>"+raw+"</t>").getBytes(StandardCharsets.UTF_8))).getDocumentElement().getTextContent();
    }
    private static void messages(List<List<String>> rows, List<List<String>> metadata, Models.MessageFilter q) {
        Results.protocol(rows.getFirst().equals(MESSAGE_COLUMNS));
        Results.protocol(metadata.equals(List.of(List.of("field","value"),List.of("from",Inputs.time(q.from())),List.of("to",Inputs.time(q.to())),
            List.of("status",q.status() == null ? "" : q.status()),List.of("type",q.type() == null ? "" : q.type().name()),
            List.of("row_count",Integer.toString(rows.size()-1)),List.of("time_semantics","created_at>=from;created_at<to"))));
        String previous = "";
        for (List<String> r : rows.subList(1,rows.size())) {
            Instant at = Results.timestamp(r.get(1));
            Results.protocol(r.get(0).matches("[!-~]{1,128}") && r.get(0).compareTo(previous) > 0 && !at.isBefore(q.from()) && at.isBefore(q.to())
                && List.of("SMS","LMS").contains(r.get(2)) && Inputs.STATES.contains(r.get(3)) && List.of("NORMAL","TEST").contains(r.get(4))
                && r.get(5).matches("\\*{8}[0-9]{4}") && (q.status() == null || q.status().equals(r.get(3)))
                && (q.type() == null || q.type().name().equals(r.get(2))));
            for (String v : r.subList(6,9)) Results.protocol(v.matches("0|[1-9][0-9]{0,3}"));
            Results.protocol(Integer.parseInt(r.get(6)) <= 64 && Integer.parseInt(r.get(7)) >= 1 && Integer.parseInt(r.get(7)) <= 2000 && r.get(8).equals("0"));
            previous = r.get(0);
        }
    }
    private static void wallet(List<List<String>> rows, List<List<String>> metadata, Models.MessageFilter q) {
        Results.protocol(rows.getFirst().equals(List.of("entry_id","kind","delta_minor","created_at")));
        BigInteger sum = BigInteger.ZERO; Instant previousTime = null; String previousID = "";
        for (List<String> r : rows.subList(1,rows.size())) {
            Instant at = Results.timestamp(r.get(3));
            Results.protocol(r.get(0).matches("[!-~]{1,128}") && List.of("CREDIT","DEBIT","CAPTURE","ADJUSTMENT").contains(r.get(1))
                && r.get(2).matches("-?(0|[1-9][0-9]{0,18})") && !r.get(2).equals("-0")
                && !at.isBefore(q.from()) && at.isBefore(q.to())
                && (previousTime == null || at.isAfter(previousTime) || at.equals(previousTime) && r.get(0).compareTo(previousID) > 0));
            long delta = Long.parseLong(r.get(2));
            Results.protocol(delta != 0 && (!r.get(1).equals("CREDIT") || delta > 0)
                && (!List.of("DEBIT","CAPTURE").contains(r.get(1)) || delta < 0));
            sum = sum.add(BigInteger.valueOf(delta)); previousTime = at; previousID = r.get(0);
        }
        Results.protocol(metadata.equals(List.of(List.of("field","value"),List.of("from",Inputs.time(q.from())),List.of("until",Inputs.time(q.to())),
            List.of("row_count",Integer.toString(rows.size()-1)),List.of("delta_sum_minor",sum.toString()))));
    }
}
