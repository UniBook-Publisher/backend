package com.unibook.publisher.common.exception;

import com.unibook.publisher.common.enums.ContractStatus;
import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.common.exception.badrequest.BadRequestException;
import com.unibook.publisher.common.exception.badrequest.InvalidAssignableRoleException;
import com.unibook.publisher.common.exception.business.BusinessRuleViolationException;
import com.unibook.publisher.common.exception.business.FileUploadException;
import com.unibook.publisher.common.exception.business.InvalidStaffRoleException;
import com.unibook.publisher.common.exception.conflict.DuplicateResourceException;
import com.unibook.publisher.common.exception.notfound.FileNotFoundException;
import com.unibook.publisher.common.exception.notfound.ResourceNotFoundException;
import com.unibook.publisher.common.exception.security.ForbiddenActionException;
import com.unibook.publisher.common.exception.security.InvalidCredentialsException;
import com.unibook.publisher.common.exception.state.InvalidStateTransitionException;
import com.unibook.publisher.common.exception.storage.FileReadException;
import com.unibook.publisher.common.exception.storage.FileStorageException;
import com.unibook.publisher.common.logging.AppLogger;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler(mock(AppLogger.class));
    }

    @Test
    @DisplayName("InvalidStateTransitionException повертає 422 з метаданими станів")
    void handleInvalidStateTransitionException() {
        UUID id = UUID.randomUUID();
        InvalidStateTransitionException ex = new InvalidStateTransitionException(
                "Manuscript", id, ContractStatus.TERMINATED, ContractStatus.ACTIVE, Set.of()
        );

        ProblemDetail detail = handler.handleInvalidState(ex);

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT.value(), detail.getStatus());
        assertEquals("Недопустимий перехід між станами", detail.getTitle());
        assertNotNull(detail.getProperties());
        assertEquals("Manuscript", detail.getProperties().get("entityName"));
        assertEquals(id, detail.getProperties().get("entityId"));
        assertEquals(ContractStatus.TERMINATED, detail.getProperties().get("currentStatus"));
        assertEquals(ContractStatus.ACTIVE, detail.getProperties().get("targetStatus"));
        assertEquals(Set.of(), detail.getProperties().get("allowedTransitions"));
    }

    @Test
    @DisplayName("ResourceNotFoundException повертає 404 NOT_FOUND")
    void handleResourceNotFoundException() {
        ResourceNotFoundException ex = new ResourceNotFoundException("Рукопис", UUID.randomUUID());

        ProblemDetail detail = handler.handleNotFound(ex);

        assertEquals(HttpStatus.NOT_FOUND.value(), detail.getStatus());
        assertEquals("Ресурс не знайдено", detail.getTitle());
    }

    @Test
    @DisplayName("FileStorageException повертає 404 NOT_FOUND")
    void handleFileStorageException() {
        FileStorageException ex = new FileStorageException("draft.pdf") {};

        ProblemDetail detail = handler.handleNotFound(ex);

        assertEquals(HttpStatus.NOT_FOUND.value(), detail.getStatus());
        assertEquals("Файл не знайдено", detail.getTitle());
        assertEquals("Помилка при спробі доступу до сховища для файлу draft.pdf", detail.getDetail());
    }

    @Test
    @DisplayName("BusinessRuleViolationException та InvalidStaffRoleException повертають 422 UNPROCESSABLE_CONTENT")
    void handleBusinessRuleViolationException() {
        BusinessRuleViolationException ex = new BusinessRuleViolationException("Порушення бізнес-правила");
        ProblemDetail detail = handler.handleBusinessRuleViolation(ex);

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT.value(), detail.getStatus());
        assertEquals("Порушення бізнес-правила", detail.getTitle());

        UUID userId = UUID.randomUUID();
        InvalidStaffRoleException staffRoleEx = new InvalidStaffRoleException(userId, UserRole.EDITOR, UserRole.AUTHOR);
        ProblemDetail staffDetail = handler.handleBusinessRuleViolation(staffRoleEx);

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT.value(), staffDetail.getStatus());
        assertTrue(staffDetail.getDetail().contains(userId.toString()));
    }

    @Test
    @DisplayName("BadRequestException та InvalidAssignableRoleException повертають 400 BAD_REQUEST")
    void handleBadRequestException() {
        BadRequestException baseEx = new BadRequestException("Помилка запиту") {};
        ProblemDetail baseDetail = handler.handleBadRequest(baseEx);

        assertEquals(HttpStatus.BAD_REQUEST.value(), baseDetail.getStatus());
        assertEquals("Некоректний запит", baseDetail.getTitle());
        assertEquals("Помилка запиту", baseDetail.getDetail());

        InvalidAssignableRoleException roleEx = new InvalidAssignableRoleException(UserRole.AUTHOR);
        ProblemDetail roleDetail = handler.handleBadRequest(roleEx);

        assertEquals(HttpStatus.BAD_REQUEST.value(), roleDetail.getStatus());
        assertEquals("Некоректний запит", roleDetail.getTitle());
        assertTrue(roleDetail.getDetail().contains("AUTHOR"));
    }

    @Test
    @DisplayName("MethodArgumentTypeMismatchException повертає 400 BAD_REQUEST")
    void handleTypeMismatch() {
        MethodArgumentTypeMismatchException ex = mock(MethodArgumentTypeMismatchException.class);
        when(ex.getName()).thenReturn("role");

        ProblemDetail detail = handler.handleTypeMismatch(ex);

        assertEquals(HttpStatus.BAD_REQUEST.value(), detail.getStatus());
        assertEquals("Некоректний параметр запиту", detail.getTitle());
        assertEquals("Некоректне значення параметра 'role'", detail.getDetail());
    }

    @Test
    @DisplayName("MissingServletRequestParameterException повертає 400 BAD_REQUEST")
    void handleMissingRequestParameter() {
        MissingServletRequestParameterException ex =
                new MissingServletRequestParameterException("role", "UserRole");

        ProblemDetail detail = handler.handleMissingRequestParameter(ex);

        assertEquals(HttpStatus.BAD_REQUEST.value(), detail.getStatus());
        assertEquals("Відсутній параметр запиту", detail.getTitle());
        assertEquals("Відсутній обов'язковий параметр запиту: 'role'", detail.getDetail());
    }

    @Test
    @DisplayName("DuplicateResourceException повертає 409 CONFLICT")
    void handleDuplicateResourceException() {
        DuplicateResourceException ex = new DuplicateResourceException("Дублікат");

        ProblemDetail detail = handler.handleDuplicateResource(ex);

        assertEquals(HttpStatus.CONFLICT.value(), detail.getStatus());
        assertEquals("Конфлікт даних", detail.getTitle());
    }

    @Test
    @DisplayName("ForbiddenActionException повертає 403 FORBIDDEN")
    void handleForbiddenActionException() {
        ForbiddenActionException ex = new ForbiddenActionException("Дія заборонена");

        ProblemDetail detail = handler.handleForbidden(ex);

        assertEquals(HttpStatus.FORBIDDEN.value(), detail.getStatus());
        assertEquals("Заборонена дія", detail.getTitle());
    }

    @Test
    @DisplayName("InvalidCredentialsException повертає 401 UNAUTHORIZED")
    void handleInvalidCredentialsException() {
        InvalidCredentialsException ex = new InvalidCredentialsException();

        ProblemDetail detail = handler.handleInvalidCredentials(ex);

        assertEquals(HttpStatus.UNAUTHORIZED.value(), detail.getStatus());
        assertEquals("Помилка автентифікації", detail.getTitle());
    }

    @Test
    @DisplayName("AccessDeniedException повертає 403 з повідомленням або дефолтним текстом")
    void handleAccessDenied() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/v1/manuscripts/123");

        ProblemDetail withMessage = handler.handleAccessDenied(new AccessDeniedException("Доступ заборонено"), request);
        assertEquals(HttpStatus.FORBIDDEN.value(), withMessage.getStatus());
        assertEquals("Доступ заборонено", withMessage.getDetail());
        assertEquals("/api/v1/manuscripts/123", withMessage.getProperties().get("path"));

        ProblemDetail withoutMessage = handler.handleAccessDenied(new AccessDeniedException(null), request);
        assertEquals("You do not have permission to access this resource", withoutMessage.getDetail());
    }

    @Test
    @DisplayName("BadCredentialsException повертає 401 UNAUTHORIZED")
    void handleBadCredentials() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/v1/auth/login");

        ProblemDetail detail = handler.handleBadCredentials(new BadCredentialsException("Bad"), request);

        assertEquals(HttpStatus.UNAUTHORIZED.value(), detail.getStatus());
        assertEquals("Bad credentials", detail.getTitle());
        assertEquals("Invalid username or password", detail.getDetail());
        assertEquals("/api/v1/auth/login", detail.getProperties().get("path"));
    }

    @Test
    @DisplayName("AuthenticationException повертає 401 з повідомленням або дефолтним текстом")
    void handleAuthentication() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/v1/users/me");

        AuthenticationException withMsg = new AuthenticationException("Token expired") {};
        ProblemDetail detailWithMsg = handler.handleAuthentication(withMsg, request);
        assertEquals(HttpStatus.UNAUTHORIZED.value(), detailWithMsg.getStatus());
        assertEquals("Token expired", detailWithMsg.getDetail());

        AuthenticationException withoutMsg = new AuthenticationException(null) {};
        ProblemDetail detailWithoutMsg = handler.handleAuthentication(withoutMsg, request);
        assertEquals("Authentication is required to access this resource", detailWithoutMsg.getDetail());
    }

    @Test
    @DisplayName("FileNotFoundException повертає 400 BAD_REQUEST")
    void handleFileNotFound() {
        FileNotFoundException ex = new FileNotFoundException("draft.pdf");

        ProblemDetail detail = handler.handleFileNotFound(ex);

        assertEquals(HttpStatus.BAD_REQUEST.value(), detail.getStatus());
        assertEquals("Поганий запит на завантаження файлу", detail.getTitle());
        assertEquals("Файл за ID: draft.pdf не знайдено", detail.getDetail());
    }

    @Test
    @DisplayName("FileReadException повертає 500 INTERNAL_SERVER_ERROR")
    void handleFileRead() {
        FileReadException ex = new FileReadException("draft.pdf", new IOException("Read error"));

        ProblemDetail detail = handler.handleFileRead(ex);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), detail.getStatus());
        assertEquals("Помилка читання файлу", detail.getTitle());
    }

    @Test
    @DisplayName("MaxUploadSizeExceededException повертає 413 CONTENT_TOO_LARGE")
    void handleMaxUploadSize() {
        MaxUploadSizeExceededException ex = new MaxUploadSizeExceededException(10_485_760L);

        ProblemDetail detail = handler.handleMaxUploadSize(ex);

        assertEquals(HttpStatus.CONTENT_TOO_LARGE.value(), detail.getStatus());
        assertEquals("Файл завеликий", detail.getTitle());
    }

    @Test
    @DisplayName("FileUploadException повертає 400 з detail із cause або message")
    void handleFileUploadException() {
        FileUploadException withCause = new FileUploadException("Помилка завантаження", new RuntimeException("S3 timeout"));
        ProblemDetail detailWithCause = handler.handleCoverVersionUpload(withCause);
        assertEquals(HttpStatus.BAD_REQUEST.value(), detailWithCause.getStatus());
        assertEquals("Помилка завантаження", detailWithCause.getTitle());
        assertEquals("S3 timeout", detailWithCause.getDetail());

        FileUploadException withoutCause = new FileUploadException("Помилка без причини", null);
        ProblemDetail detailWithoutCause = handler.handleCoverVersionUpload(withoutCause);
        assertEquals("Помилка без причини", detailWithoutCause.getDetail());
    }

    @Test
    @DisplayName("Загальний DomainException повертає 400 BAD_REQUEST з заголовком 'Доменна помилка'")
    void handleDomainException() {
        DomainException ex = new DomainException("Помилка бізнес-домену") {};

        ProblemDetail detail = handler.handleDomainException(ex);

        assertEquals(HttpStatus.BAD_REQUEST.value(), detail.getStatus());
        assertEquals("Доменна помилка", detail.getTitle());
        assertEquals("Помилка бізнес-домену", detail.getDetail());
        assertNotNull(detail.getProperties().get("timestamp"));
    }

    @Test
    @DisplayName("IllegalArgumentException повертає 400 BAD_REQUEST")
    void handleIllegalArgumentException() {
        IllegalArgumentException ex = new IllegalArgumentException("Некоректний аргумент");

        ProblemDetail detail = handler.handleIllegalArgumentException(ex);

        assertEquals(HttpStatus.BAD_REQUEST.value(), detail.getStatus());
        assertEquals("Некоректний аргумент", detail.getTitle());
        assertEquals("Некоректний аргумент", detail.getDetail());
    }

    @Test
    @DisplayName("RuntimeException повертає 500 INTERNAL_SERVER_ERROR")
    void handleServerSideException() {
        RuntimeException ex = new RuntimeException("Непередбачена помилка");

        ProblemDetail detail = handler.handleServerSideException(ex);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), detail.getStatus());
        assertEquals("Помилка сервера", detail.getTitle());
        assertEquals("Непередбачена помилка", detail.getDetail());
    }

    @Test
    @DisplayName("MethodArgumentNotValidException повертає 400 з картою помилок валідації (включно з null defaultMessage)")
    void handleValidation() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "target");
        bindingResult.addError(new FieldError("target", "email", "Пошта не може бути порожньою"));
        bindingResult.addError(new FieldError("target", "email", "Некоректний формат пошти"));
        bindingResult.addError(new FieldError("target", "title", null, false, null, null, null));

        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(null, bindingResult);

        ProblemDetail detail = handler.handleValidation(ex);

        assertEquals(HttpStatus.BAD_REQUEST.value(), detail.getStatus());
        assertEquals("Помилка валідації вхідних даних", detail.getDetail());
        assertNotNull(detail.getProperties());
        @SuppressWarnings("unchecked")
        Map<String, List<String>> errors = (Map<String, List<String>>) detail.getProperties().get("errors");
        assertNotNull(errors);
        assertEquals(2, errors.get("email").size());
        assertTrue(errors.get("email").contains("Пошта не може бути порожньою"));
        assertTrue(errors.get("title").contains("Некоректне значення"));
    }

    @Test
    @DisplayName("HttpMessageNotReadableException покриває всі гілки cause")
    void handleInvalidJson_AllBranches() {
        ProblemDetail emptyBody = handler.handleInvalidJson(
                new HttpMessageNotReadableException("Empty body", (HttpInputMessage) null)
        );
        assertEquals("Тіло HTTP-запиту порожнє або відсутнє", emptyBody.getDetail());

        Throwable nullMsgCause = new RuntimeException((String) null);
        ProblemDetail nullMsgDetail = handler.handleInvalidJson(
                new HttpMessageNotReadableException("Empty", nullMsgCause, (HttpInputMessage) null)
        );
        assertEquals("Тіло HTTP-запиту порожнє або відсутнє", nullMsgDetail.getDetail());

        Throwable genericCause = new RuntimeException("Unexpected token");
        ProblemDetail genericDetail = handler.handleInvalidJson(
                new HttpMessageNotReadableException("Syntax", genericCause, (HttpInputMessage) null)
        );
        assertEquals("Некоректний синтаксис або формат JSON-запиту", genericDetail.getDetail());

        UnrecognizedPropertyException unrecognizedCause = mock(UnrecognizedPropertyException.class);
        when(unrecognizedCause.getPropertyName()).thenReturn("unknownField");
        ProblemDetail unrecognizedDetail = handler.handleInvalidJson(
                new HttpMessageNotReadableException("Unknown property", unrecognizedCause, (HttpInputMessage) null)
        );
        assertEquals("Передано невідоме поле: 'unknownField'", unrecognizedDetail.getDetail());

        InvalidFormatException invalidFormatEmptyPath = mock(InvalidFormatException.class);
        when(invalidFormatEmptyPath.getPath()).thenReturn(List.of());
        ProblemDetail invalidFormatEmptyDetail = handler.handleInvalidJson(
                new HttpMessageNotReadableException("Invalid format", invalidFormatEmptyPath, (HttpInputMessage) null)
        );
        assertEquals("Некоректний тип значення для поля: 'поле'", invalidFormatEmptyDetail.getDetail());

        JacksonException.Reference refRole = mock(JacksonException.Reference.class);
        when(refRole.getPropertyName()).thenReturn("role");
        InvalidFormatException invalidFormatWithPath = mock(InvalidFormatException.class);
        when(invalidFormatWithPath.getPath()).thenReturn(List.of(refRole));
        ProblemDetail invalidFormatWithDetail = handler.handleInvalidJson(
                new HttpMessageNotReadableException("Invalid format", invalidFormatWithPath, (HttpInputMessage) null)
        );
        assertEquals("Некоректний тип значення для поля: 'role'", invalidFormatWithDetail.getDetail());

        MismatchedInputException mismatchedEmptyPath = mock(MismatchedInputException.class);
        when(mismatchedEmptyPath.getPath()).thenReturn(List.of());
        ProblemDetail mismatchedEmptyDetail = handler.handleInvalidJson(
                new HttpMessageNotReadableException("Mismatched", mismatchedEmptyPath, (HttpInputMessage) null)
        );
        assertEquals("Несумісна структура даних або відсутнє обов'язкове поле: 'тіло запиту'", mismatchedEmptyDetail.getDetail());

        JacksonException.Reference refUserId = mock(JacksonException.Reference.class);
        when(refUserId.getPropertyName()).thenReturn("user_id");
        MismatchedInputException mismatchedWithPath = mock(MismatchedInputException.class);
        when(mismatchedWithPath.getPath()).thenReturn(List.of(refUserId));
        ProblemDetail mismatchedWithDetail = handler.handleInvalidJson(
                new HttpMessageNotReadableException("Mismatched", mismatchedWithPath, (HttpInputMessage) null)
        );
        assertEquals("Несумісна структура даних або відсутнє обов'язкове поле: 'user_id'", mismatchedWithDetail.getDetail());
    }
}