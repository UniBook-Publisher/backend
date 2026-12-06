package com.unibook.publisher.common.exception.badrequest;

public class FileTooLargeException extends BadRequestException {
    public FileTooLargeException(long maxSizeBytes) {
        super(String.format("Розмір файлу перевищує допустимий ліміт %d МБ", maxSizeBytes / (1024 * 1024)));
    }
}
