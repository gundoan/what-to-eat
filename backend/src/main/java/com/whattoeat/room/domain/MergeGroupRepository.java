package com.whattoeat.room.domain;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MergeGroupRepository extends JpaRepository<MergeGroup, Long> {

	List<MergeGroup> findByRoomAndStatus(Room room, MergeGroupStatus status);

	/** 화면에 보여줄 그룹들. 그룹마다 메뉴를 따로 읽지 않도록 그룹, 든 메뉴, 메뉴 정보를 한 번에 읽는다. */
	@Query("select g from MergeGroup g join fetch g.members m join fetch m.menu where g.room = :room")
	List<MergeGroup> findWithMenusByRoom(Room room);

}
