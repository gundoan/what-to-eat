package com.whattoeat.room.domain;

import java.time.Instant;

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
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 정리 기록({@link MergeGroup})에 든 메뉴 하나. {@link MergeGroup}을 통해서만 만든다.
 */
@Entity
@Table(name = "merge_group_member")
public class MergeGroupMember {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "merge_group_id", nullable = false, updatable = false)
	private MergeGroup mergeGroup;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "menu_id", nullable = false, updatable = false)
	private Menu menu;

	/** 예전에 "합칠까요?"에 대한 답을 적던 칸이다. 지금은 묻지 않고 정리하므로 늘 AGREED로 적는다. */
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private MergeAnswer answer;

	private Instant answeredAt;

	protected MergeGroupMember() {
	}

	private MergeGroupMember(MergeGroup mergeGroup, Menu menu, Instant now) {
		this.mergeGroup = mergeGroup;
		this.menu = menu;
		this.answer = MergeAnswer.AGREED;
		this.answeredAt = now;
	}

	/** 묻지 않고 정리한 메뉴. */
	static MergeGroupMember agreed(MergeGroup mergeGroup, Menu menu, Instant now) {
		return new MergeGroupMember(mergeGroup, menu, now);
	}

	Menu getMenu() {
		return menu;
	}

}
