package com.unibook.publisher.identity.entity.response;

import java.io.InputStream;

public record AvatarContent(
        InputStream stream,
        String contentType
) {
}
