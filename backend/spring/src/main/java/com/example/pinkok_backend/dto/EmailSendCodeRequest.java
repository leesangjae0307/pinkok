package com.example.pinkok_backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

/** 회원가입 이메일 인증번호 받기. */
@Getter
@Setter
public class EmailSendCodeRequest {

    @NotBlank
    @Email
    private String email;
}
