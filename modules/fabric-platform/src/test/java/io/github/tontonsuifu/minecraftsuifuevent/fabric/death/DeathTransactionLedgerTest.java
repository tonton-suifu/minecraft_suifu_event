package io.github.tontonsuifu.minecraftsuifuevent.fabric.death;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeathTransactionLedgerTest {

    @Test
    void オフラインメンバーが正本に残る間は空キューでも取引を保持して後から追加できる() {
        DeathTransactionLedger ledger = new DeathTransactionLedger();
        GroupId groupId = new GroupId(UUID.randomUUID());
        UUID transactionId = UUID.randomUUID();
        UUID onlinePlayer = UUID.randomUUID();
        UUID offlinePlayer = UUID.randomUUID();

        DeathTransactionLedger.Transaction transaction =
                ledger.transaction(groupId, transactionId);
        assertNotNull(transaction);
        transaction.enqueue(onlinePlayer, DeathTransactionLedger.Phase.KILL_REQUIRED);
        transaction.players.remove(onlinePlayer);

        assertFalse(ledger.completeIfDomainFinished(transactionId, false));
        assertTrue(ledger.isPending(transactionId));

        DeathTransactionLedger.Transaction retained =
                ledger.transaction(groupId, transactionId);
        assertNotNull(retained);
        retained.enqueue(offlinePlayer, DeathTransactionLedger.Phase.KILL_REQUIRED);
        assertEquals(1, retained.players.size());
        assertEquals(
                DeathTransactionLedger.Phase.KILL_REQUIRED,
                retained.players.get(offlinePlayer).phase
        );
    }

    @Test
    void 正本の死亡処理とローカルキューの両方が空になった時だけ完了する() {
        DeathTransactionLedger ledger = new DeathTransactionLedger();
        GroupId groupId = new GroupId(UUID.randomUUID());
        UUID transactionId = UUID.randomUUID();

        ledger.transaction(groupId, transactionId);

        assertTrue(ledger.completeIfDomainFinished(transactionId, true));
        assertFalse(ledger.isPending(transactionId));
        // 完了済みIDの再送は新規取引を作らない。
        assertEquals(null, ledger.transaction(groupId, transactionId));
    }
}
