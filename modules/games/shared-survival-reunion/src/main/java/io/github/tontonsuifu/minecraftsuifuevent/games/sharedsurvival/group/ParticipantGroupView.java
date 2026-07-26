package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group;

/**
 * 一般参加者へ公開してよい所属情報。
 *
 * <p>仲間を探す企画性を守るため、メンバー名とグループIDを意図的に持たない。</p>
 *
 * @param memberCount 自分を含むグループ人数
 */
public record ParticipantGroupView(int memberCount) {

    public ParticipantGroupView {
        if (memberCount < 2 || memberCount > 3) {
            throw new IllegalArgumentException("グループ人数は2人または3人である必要があります");
        }
    }
}
