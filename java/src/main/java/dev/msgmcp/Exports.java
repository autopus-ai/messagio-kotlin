package dev.msgmcp;

final class Exports {
    static final String MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    /** Validates a workbook the generated export operation answered (8 MiB cap, no redirect). */
    static Models.Download download(Transport transport, byte[] body, String filename, Models.MessageFilter query) {
        Workbook.validate(body,filename.equals("wallet-ledger.xlsx"),query,transport);
        return new Models.Download(body,filename,MIME);
    }
}
