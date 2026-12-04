package com.unibook.publisher.common.exception.notfound;

import java.util.UUID;

public class AvatarNotFoundException extends ResourceNotFoundException {
    public AvatarNotFoundException(UUID userId) {
        super(String.format("Аватарку користувача %s не знайдено", userId));
    }
}
