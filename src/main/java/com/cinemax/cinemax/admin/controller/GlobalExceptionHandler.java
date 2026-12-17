package com.cinemax.cinemax.admin.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@ControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ModelAndView handleMaxUploadSizeExceeded(HttpServletRequest request, MaxUploadSizeExceededException ex) {
        String uri = request.getRequestURI();
        if (uri != null && uri.contains("/admin/tambah-film")) {
            return new ModelAndView("redirect:/admin/tambah-film?error=filetoolarge");
        }
        if (uri != null && uri.contains("/admin/edit-film")) {
            return new ModelAndView("redirect:/admin/manajemen-film?error=filetoolarge");
        }
        if (uri != null && uri.contains("/admin/tambah-promosi")) {
            return new ModelAndView("redirect:/admin/tambah-promosi?error=filetoolarge");
        }
        if (uri != null && uri.contains("/admin/edit-promosi")) {
            return new ModelAndView("redirect:/admin/manajemen-promosi?error=filetoolarge");
        }
        return new ModelAndView("redirect:/admin/dashboard?error=filetoolarge");
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<String> handleResponseStatusException(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(ex.getReason());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<String> handleNoResourceFound(NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Resource tidak ditemukan.");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<String> handleMissingParam(MissingServletRequestParameterException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body("Parameter wajib tidak lengkap: " + ex.getParameterName());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public void handleAccessDenied(AccessDeniedException ex) {
        throw ex;
    }

    @ExceptionHandler(Exception.class)
    public ModelAndView handleException(HttpServletRequest request, Exception ex) throws Exception {
        log.error("Unhandled exception on {}", request.getRequestURI(), ex);
        throw ex;
    }
}
