package com.unibook.publisher.common.scheduling;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// Ідентифікатор інстансу для логів і колонки locked_by у таблиці shedlock
@Component
public class InstanceInfo {

    private final String id;

    public InstanceInfo(@Value("${app.instance-id:}") String configuredId,
                        @Value("${server.port:8080}") String port) {
        this.id = configuredId.isBlank() ? "instance:" + port : configuredId;
    }

    public String id() {
        return id;
    }
}
