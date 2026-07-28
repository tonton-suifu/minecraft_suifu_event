package io.github.tontonsuifu.minecraftsuifuevent.core.game;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GameSessionTest {

    @Test
    @DisplayName("仕様で定めた5経路以外の状態遷移を許可しない")
    void permitsOnlyDefinedTransitions() {
        Set<String> allowed = Set.of(
                "WAITING->COUNTDOWN",
                "COUNTDOWN->WAITING",
                "COUNTDOWN->RUNNING",
                "RUNNING->FINISHED",
                "RECOVERING->RUNNING",
                "RECOVERING->WAITING",
                "FINISHED->WAITING"
        );

        for (GameState current : GameState.values()) {
            for (GameState next : GameState.values()) {
                assertEquals(
                        allowed.contains(current + "->" + next),
                        current.canTransitionTo(next),
                        () -> current + " -> " + next
                );
            }
        }
    }

    @Test
    @DisplayName("通常の試合状態を定められた順番で遷移できる")
    void transitionsInNormalOrder() {
        GameSession session = new GameSession(new GameSessionId(UUID.randomUUID()));

        session.transitionTo(GameState.COUNTDOWN);
        session.transitionTo(GameState.RUNNING);
        session.transitionTo(GameState.FINISHED);
        session.transitionTo(GameState.WAITING);

        assertEquals(GameState.WAITING, session.state());
    }

    @Test
    @DisplayName("カウントダウンを中止して待機状態へ戻せる")
    void cancelsCountdown() {
        GameSession session = new GameSession();
        session.transitionTo(GameState.COUNTDOWN);

        session.transitionTo(GameState.WAITING);

        assertEquals(GameState.WAITING, session.state());
    }

    @Test
    @DisplayName("許可されていない状態の飛び越しを拒否する")
    void rejectsInvalidTransition() {
        GameSession session = new GameSession();

        assertThrows(
                StateTransitionException.class,
                () -> session.transitionTo(GameState.RUNNING)
        );
        assertEquals(GameState.WAITING, session.state());
    }

    @Test
    @DisplayName("終了処理の二重適用を拒否する")
    void rejectsDuplicateFinish() {
        GameSession session = new GameSession();
        session.transitionTo(GameState.COUNTDOWN);
        session.transitionTo(GameState.RUNNING);
        session.transitionTo(GameState.FINISHED);

        assertThrows(
                StateTransitionException.class,
                () -> session.transitionTo(GameState.FINISHED)
        );
        assertEquals(GameState.FINISHED, session.state());
    }

    @Test
    @DisplayName("自動採番した試合IDは試合ごとに異なる")
    void createsUniqueSessionIds() {
        assertNotEquals(new GameSession().id(), new GameSession().id());
    }

    @Test
    @DisplayName("保存済み試合を復旧待機状態で構築して再開できる")
    void restoresSessionInRecoveringStateAndResumes() {
        GameSessionId id = new GameSessionId(UUID.randomUUID());

        GameSession restored = GameSession.restoreForRecovery(id);

        assertEquals(id, restored.id());
        assertEquals(GameState.RECOVERING, restored.state());
        restored.transitionTo(GameState.RUNNING);
        assertEquals(GameState.RUNNING, restored.state());
    }

    @Test
    @DisplayName("復旧待機状態からリセットして通常の待機状態へ戻せる")
    void resetsRecoveringSessionToWaiting() {
        GameSession restored = GameSession.restoreForRecovery(
                new GameSessionId(UUID.randomUUID())
        );

        restored.transitionTo(GameState.WAITING);

        assertEquals(GameState.WAITING, restored.state());
    }

    @Test
    @DisplayName("復旧待機状態から許可されていない状態へ遷移できない")
    void rejectsInvalidRecoveryTransition() {
        GameSession restored = GameSession.restoreForRecovery(
                new GameSessionId(UUID.randomUUID())
        );

        assertThrows(
                StateTransitionException.class,
                () -> restored.transitionTo(GameState.FINISHED)
        );
        assertEquals(GameState.RECOVERING, restored.state());
    }
    @Test
    void 終了済みセッションを直接復元できる() {
        GameSessionId id = GameSessionId.create();

        GameSession restored = GameSession.restoreFinished(id);

        assertEquals(id, restored.id());
        assertEquals(GameState.FINISHED, restored.state());
    }
}
