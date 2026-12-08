package com.unibook.publisher.common.exception.business;

import com.unibook.publisher.common.enums.UserRole;

import java.util.UUID;

public class InvalidStaffRoleException extends BusinessRuleViolationException {
  public InvalidStaffRoleException(UUID userId, UserRole expectedRole, UserRole actualRole) {
    super(String.format(
            "Користувач %s має роль %s, але для цього призначення потрібна роль %s",
            userId,
            actualRole,
            expectedRole
    ));
  }
}