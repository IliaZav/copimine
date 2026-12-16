package me.copimine.fabric;

import java.util.*;
import me.copimine.worldcore.api.WorldAccessResult;

/** Read-only reconciliation. No connection to the writable production database. */
public final class ImportChecks {
    public enum ElectionStage {
        NONE, PREPARATION, APPLICATIONS, REVIEW, DEBATES, VOTING, COUNTING, SECOND_ROUND, FINISHED, PRESIDENT_TERM
    }
    public enum AdminStatus {
        DRAFT, APPLICATIONS_OPEN, APPLICATIONS_CLOSED, BALLOTS_OPEN, VOTING_OPEN, COUNTING,
        FINISHED, CANCELLED, SECOND_ROUND_REQUIRED
    }
    public record Election(ElectionStage stage, AdminStatus status) {}
    public static Election election(String stage, String status) {
        String key=status.strip().toUpperCase(Locale.ROOT);
        var admin=switch(key) {
            case "ACTIVE" -> AdminStatus.APPLICATIONS_OPEN;
            case "PAUSED" -> AdminStatus.APPLICATIONS_CLOSED;
            case "ENDED" -> AdminStatus.FINISHED;
            case "RESET","CANCELLED_FORCE" -> AdminStatus.CANCELLED;
            default -> AdminStatus.valueOf(key);
        };
        return new Election(ElectionStage.valueOf(stage.strip().toUpperCase(Locale.ROOT)),admin);
    }

    public record Account(UUID owner,String scope,String currency) {}
    public record Balance(Account account,long amount) {}
    public static Map<Account,Long> ledger(List<Balance> rows) {
        var balances=new HashMap<Account,Long>();
        for (var row:rows) {
            Account a=row.account();
            if (a.owner()==null || a.scope().isBlank() || a.currency().isBlank()
                    || balances.putIfAbsent(a,row.amount())!=null)
                throw new IllegalArgumentException("Invalid or duplicate account");
        }
        return Map.copyOf(balances);
    }
    public static boolean donationPack(long amount) {
        return Set.of(50L,100L,250L,500L,1000L).contains(amount);
    }
    public static WorldAccessResult dimensions(Set<String> required,Set<String> available) {
        var missing=new TreeSet<>(required);
        missing.removeAll(available);
        if(required.isEmpty() || !missing.isEmpty())
            return new WorldAccessResult(false,false,"MISSING_DIMENSIONS",missing.toString());
        return new WorldAccessResult(true,false,"VERIFIED","All declared dimensions mapped");
    }
}
