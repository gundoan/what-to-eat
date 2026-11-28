package com.whattoeat.room.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 메뉴 정리 기록 하나: 메뉴 몇 개가 하나로 정리됐다. 남은 메뉴(대표)와, 거기에 들어간 메뉴들이 있다.
 *
 * <ul>
 * <li>{@link MergeGroupKind#AUTO}: 이름이 같은 메뉴(띄어쓰기와 대소문자 무시)를, 제안이 끝날 때 묻지 않고 하나로 정리했다.
 * 남는 메뉴는 서버가 무작위로 뽑는다.</li>
 * <li>{@link MergeGroupKind#DIRECT}: 누군가 "이 메뉴로 하기"로 자기 메뉴를 다른 메뉴(target)에 넣었다. 넣은 메뉴가 남는다.</li>
 * </ul>
 * 이름은 다시 정하지 않고 남는 메뉴의 원래 이름을 쓴다(같은 제육이라도 가게마다 맛이 다르니까).
 * 예전에는 "합칠까요?"라고 묻고 답을 모았다. DB의 상태(status)와 답(answer) 칸은 그때 만든 것이라,
 * 지금은 늘 "합쳐짐"과 "동의"로 적는다(docs/decisions.md 60번).
 */
@Entity
@Table(name = "merge_group")
public class MergeGroup {

	/** 정리하려면 서로 다른 메뉴가 2개 이상이어야 한다. */
	private static final int MIN_MENUS = 2;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id", nullable = false, updatable = false)
	private Room room;

	@Column(nullable = false, updatable = false, length = PublicId.LENGTH)
	private String publicId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private MergeGroupKind kind;

	/** 지금은 늘 MERGED다. 예전에 묻던 때의 기록에는 PENDING이나 NOT_MERGED가 남아 있을 수 있다. */
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private MergeGroupStatus status;

	/** 정리되고 남은 메뉴(대표). */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "representative_menu_id")
	private Menu representative;

	/** "이 메뉴로 하기"에서 넣은 메뉴. 이름이 같아서 정리한 것이면 비어 있다. */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "target_menu_id")
	private Menu target;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private Instant resolvedAt;

	@OneToMany(mappedBy = "mergeGroup", cascade = CascadeType.PERSIST)
	@OrderBy("id")
	private List<MergeGroupMember> members = new ArrayList<>();

	protected MergeGroup() {
	}

	/** menus를 representative 하나만 남기고 정리한다. 나머지 메뉴는 representative를 가리키게 된다. */
	private MergeGroup(Room room, MergeGroupKind kind, List<Menu> menus, Menu target, Menu representative,
			Instant now) {
		this.room = room;
		this.publicId = PublicId.generate();
		this.kind = kind;
		this.status = MergeGroupStatus.MERGED;
		this.representative = representative;
		this.target = target;
		this.createdAt = now;
		this.resolvedAt = now;
		for (Menu menu : menus) {
			members.add(MergeGroupMember.agreed(this, menu, now));
			if (!menu.getId().equals(representative.getId())) {
				menu.mergeInto(representative);
			}
		}
	}

	/**
	 * 이름이 같은 메뉴들(띄어쓰기와 대소문자만 다름)을 묻지 않고 바로 하나로 정리한다. 남는 메뉴는 서버가 무작위로 뽑는다.
	 * 이름이 같으면 따로 남겨 봐야 투표지에 같은 이름이 둘 생겨 표만 갈리므로, 물어볼 이유가 없다.
	 *
	 * @param random 남길 메뉴를 뽑을 난수. 서버가 뽑아야 화면(클라이언트)에서 결과를 조작할 수 없다
	 */
	public static MergeGroup sameMenus(Room room, List<Menu> menus, RandomGenerator random, Instant now) {
		requireDifferentMenus(menus);
		return new MergeGroup(room, MergeGroupKind.AUTO, menus, null, menus.get(random.nextInt(menus.size())), now);
	}

	/**
	 * "이 메뉴로 하기": mover 메뉴를 target 메뉴에 넣는다. target이 남고, mover는 사라진다.
	 * 내 메뉴를 내려놓고 상대 메뉴로 하겠다는 것이라, 상대에게 묻지 않고 바로 된다.
	 * 할 수 있는지는 {@link MergeRules}로 먼저 확인해야 한다.
	 */
	public static MergeGroup moveInto(Room room, Menu mover, Menu target, Instant now) {
		List<Menu> menus = List.of(mover, target);
		requireDifferentMenus(menus);
		return new MergeGroup(room, MergeGroupKind.DIRECT, menus, target, target, now);
	}

	private static void requireDifferentMenus(List<Menu> menus) {
		if (menus.size() < MIN_MENUS || menus.stream().map(Menu::getId).distinct().count() != menus.size()) {
			throw new IllegalArgumentException("정리하려면 서로 다른 메뉴가 2개 이상 있어야 한다");
		}
	}

	/** 정리된 메뉴들(남은 메뉴 포함). */
	public List<Menu> getMenus() {
		return members.stream().map(MergeGroupMember::getMenu).toList();
	}

	public String getPublicId() {
		return publicId;
	}

	public MergeGroupKind getKind() {
		return kind;
	}

	public MergeGroupStatus getStatus() {
		return status;
	}

	/** 정리되고 남은 메뉴. 예전에 묻던 때의 기록 중 합쳐지지 않은 것이면 null */
	public Menu getRepresentative() {
		return representative;
	}

	/** "이 메뉴로 하기"에서 넣은 메뉴. 이름이 같아서 정리한 것이면 null */
	public Menu getTarget() {
		return target;
	}

}
