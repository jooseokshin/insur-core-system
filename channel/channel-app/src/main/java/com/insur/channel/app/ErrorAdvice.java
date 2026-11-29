package com.insur.channel.app;

import com.insur.channel.common.ChannelException;
import com.insur.channel.common.ErrorBody;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 오류 응답: {code, message}. 기간계 오류 코드(E-PRM-005 등)는 그대로 전한다.
 */
@Slf4j
@RestControllerAdvice
public class ErrorAdvice {

    @ExceptionHandler(ChannelException.class)
    ResponseEntity<ErrorBody> channel(ChannelException e) {
        if (e.getStatus().is5xxServerError()) {
            log.warn("{} {}", e.getCode(), e.getMessage());
        }
        return ResponseEntity.status(e.getStatus()).body(new ErrorBody(e.getCode(), e.getMessage()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class, MissingRequestHeaderException.class})
    ResponseEntity<ErrorBody> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(new ErrorBody("E-CHN-400", "요청 형식이 맞지 않습니다."));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ErrorBody> notFound(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorBody("E-CHN-404", "없는 주소입니다."));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorBody> unexpected(Exception e) {
        log.error("처리하지 못한 오류", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new ErrorBody("E-CHN-500", "잠시 뒤에 다시 해 주세요."));
    }
}
