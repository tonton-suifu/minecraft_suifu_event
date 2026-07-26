package io.github.tontonsuifu.minecraftsuifuevent.fabric.game;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.EscapeRankingEntry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.RestoredSharedSurvivalState;
import net.minecraft.item.ItemStack;

import java.util.List;
import java.util.Objects;

/**
 * 復元したGAME-001の各正本を、1つの稼働単位として保持します。
 *
 * <p>グループ・共有在庫・共有体力は復元時に相互整合性を検証済みの同じ
 * オブジェクトを保持します。activation後に別々のレジストリへ差し替えると
 * 同期処理とチェックポイントが異なる正本を見るため、差し替えは許可しません。</p>
 */
public final class SharedSurvivalRuntimeContext {
    private final GameSessionId sessionId;
    private final List<Participant> participants;
    private final GroupRegistry groups;
    private final GroupInventoryRegistry<ItemStack> inventories;
    private final GroupHealthRegistry health;
    private List<EscapeRankingEntry> escapeRanking;

    private SharedSurvivalRuntimeContext(
            GameSessionId sessionId,
            List<Participant> participants,
            GroupRegistry groups,
            GroupInventoryRegistry<ItemStack> inventories,
            GroupHealthRegistry health,
            List<EscapeRankingEntry> escapeRanking
    ) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        this.participants = List.copyOf(Objects.requireNonNull(participants, "participants"));
        this.groups = Objects.requireNonNull(groups, "groups");
        this.inventories = Objects.requireNonNull(inventories, "inventories");
        this.health = Objects.requireNonNull(health, "health");
        this.escapeRanking = List.copyOf(
                Objects.requireNonNull(escapeRanking, "escapeRanking")
        );
    }

    /**
     * 復元済み状態からランタイムコンテキストを作成します。
     *
     * @param restored 整合性検証済みの復元状態
     * @return 同じ正本群を保持するコンテキスト
     */
    public static SharedSurvivalRuntimeContext from(
            RestoredSharedSurvivalState<ItemStack> restored
    ) {
        Objects.requireNonNull(restored, "restored");
        return new SharedSurvivalRuntimeContext(
                restored.sessionId(),
                restored.participants(),
                restored.groups(),
                restored.inventories(),
                restored.health(),
                restored.escapeRanking()
        );
    }

    public GameSessionId sessionId() {
        return sessionId;
    }

    public List<Participant> participants() {
        return participants;
    }

    public GroupRegistry groups() {
        return groups;
    }

    public GroupInventoryRegistry<ItemStack> inventories() {
        return inventories;
    }

    public GroupHealthRegistry health() {
        return health;
    }

    /**
     * 現在の脱出順位を変更不能なスナップショットとして返します。
     */
    public synchronized List<EscapeRankingEntry> escapeRanking() {
        return escapeRanking;
    }

    /**
     * 脱出処理が確定した順位一覧へ置き換えます。
     *
     * <p>呼び出し側はサーバーメインスレッド上で、順位正本の更新完了後に
     * 呼び出してください。チェックポイント取得中の部分更新を避けるため、
     * 要素追加ではなく一覧単位で交換します。</p>
     */
    public synchronized void replaceEscapeRanking(List<EscapeRankingEntry> updated) {
        escapeRanking = List.copyOf(Objects.requireNonNull(updated, "updated"));
    }
}
