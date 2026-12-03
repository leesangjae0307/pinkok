package com.example.pinkok_backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 아이디(@username) 변경. 형식은 회원가입({@link SignupRequest})과 같은 규칙이다. */
@Getter
@Setter
public class UsernameUpdateRequest {

    @NotBlank
    @Size(min = 3, max = 30)
    @Pattern(regexp = "^[a-z0-9_]+$", message = "영문 소문자, 숫자, 밑줄(_)만 사용할 수 있습니다.")
    private String username;
}
