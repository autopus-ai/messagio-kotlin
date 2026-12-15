package dev.msgmcp;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberCashInstrumentModels.*;

/**
 * Projections for the two member cash-instrument rows. An undeclared field is ignored; a missing
 * required one, a pool row that is not this workspace's assigned row, or a split that does not
 * add up is a protocol failure rather than a silently reinterpreted value. No amount is rescaled.
 */
final class MemberCashInstrumentResults {
    private MemberCashInstrumentResults() {}
    private static final Set<String> ACCOUNT_REQUIRED = Set.of("id", "bank_code",
        "account_number", "holder_name", "state", "version");
    private static final Set<String> ACCOUNT_FIELDS = Set.of("id", "bank_code",
        "account_number", "holder_name", "state", "version", "workspace_id", "assigned_at",
        "released_at");
    private static final Set<String> CONFIRMATION_FIELDS = Set.of("refund_name", "issued_at",
        "lines", "supply_krw", "tax_krw", "fee_krw", "total_krw");
    private static final Set<String> LINE_FIELDS = Set.of("refund_id", "supply_krw", "tax_krw",
        "fee_krw", "total_krw");

    private static void fields(Map<String,Object> m, Set<String> required, Set<String> declared) {
        Results.protocol(m.keySet().containsAll(required));
    }

    /**
     * The split identity: supply plus tax is exactly the total. It is verified, never used to
     * derive either side, because recomputing supply from the total would be a second formula
     * that can disagree with the server's at a boundary.
     */
    private static void split(long supply, long tax, long total) {
        Results.protocol(supply >= 0 && tax >= 0 && total >= 0);
        Results.protocol(supply + tax == total);
    }

    static MemberVirtualAccount account(Map<String,Object> m, String workspace) {
        fields(m, ACCOUNT_REQUIRED, ACCOUNT_FIELDS);
        // This route answers the row assigned to the reading workspace. Any other state, a row
        // assigned elsewhere, or a release instant on an assigned row describes something this
        // read cannot be answering.
        Results.protocol("ASSIGNED".equals(Json.string(m, "state")));
        Results.protocol(workspace.equals(Json.string(m, "workspace_id")));
        Results.protocol(!m.containsKey("released_at"));
        String id = Json.string(m, "id");
        Results.protocol(MemberResults.identifier(id));
        String bank = Json.string(m, "bank_code");
        Results.protocol(bank.matches("[0-9]{3}"));
        String number = Json.string(m, "account_number");
        Results.protocol(number.matches("[0-9]{10,20}"));
        String holder = Json.string(m, "holder_name");
        Results.protocol(!holder.isEmpty() && holder.length() <= 80);
        long version = Json.number(m, "version");
        Results.protocol(version >= 1);
        return new MemberVirtualAccount(id, bank, number, holder,
            Results.timestamp(Json.string(m, "assigned_at")), version);
    }

    static RefundConfirmation confirmation(Map<String,Object> m, String name) {
        fields(m, CONFIRMATION_FIELDS, CONFIRMATION_FIELDS);
        // A certificate issued to a different name is not this caller's certificate.
        Results.protocol(name.equals(Json.string(m, "refund_name")));
        LocalDate issued;
        try {
            issued = LocalDate.parse(Json.string(m, "issued_at"));
        } catch (DateTimeParseException e) {
            throw MsgmcpException.protocol();
        }
        Object rows = m.get("lines");
        Results.protocol(rows instanceof List<?>);
        List<RefundConfirmationLine> lines = new ArrayList<>();
        for (Object row : (List<?>) rows) lines.add(line(Json.object(row)));
        long supply = Json.number(m, "supply_krw");
        long tax = Json.number(m, "tax_krw");
        long total = Json.number(m, "total_krw");
        split(supply, tax, total);
        return new RefundConfirmation(name, issued, List.copyOf(lines), supply, tax,
            Json.number(m, "fee_krw"), total);
    }

    private static RefundConfirmationLine line(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(LINE_FIELDS));
        String id = Json.string(m, "refund_id");
        Results.protocol(MemberResults.identifier(id));
        long supply = Json.number(m, "supply_krw");
        long tax = Json.number(m, "tax_krw");
        long total = Json.number(m, "total_krw");
        split(supply, tax, total);
        return new RefundConfirmationLine(id, supply, tax, Json.number(m, "fee_krw"), total);
    }
}
