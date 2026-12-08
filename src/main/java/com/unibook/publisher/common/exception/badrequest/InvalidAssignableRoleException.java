package com.unibook.publisher.common.exception.badrequest;

import com.unibook.publisher.common.enums.UserRole;

public class InvalidAssignableRoleException extends BadRequestException {
    public InvalidAssignableRoleException(UserRole role) {
        super("На рукопис можна призначати або знімати лише ролі EDITOR або DESIGNER, отримано: " + role);
    }
}