package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.StaffBranchAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StaffBranchAssignmentRepository extends JpaRepository<StaffBranchAssignment, Long> {

    List<StaffBranchAssignment> findByStaffUserIdOrderByAssignedAtDesc(Long staffUserId);

    List<StaffBranchAssignment> findAllByOrderByAssignedAtDesc();
}
