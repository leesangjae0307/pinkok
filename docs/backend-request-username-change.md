# 백엔드 요청: 아이디(@username) 변경 API

## 왜 필요한가

소셜 로그인(카카오·구글·네이버)으로 가입하면 아이디가 서버에서 자동으로 만들어진다.
앱의 마이페이지는 그 아이디를 `@username` 으로 보여주기만 할 뿐, 바꿀 길이 없다.

2026-12-03 기준 운영 서버(`https://api.pinkok-app.com/v3/api-docs`)를 확인했다.

- `PATCH /users/me` → `NicknameUpdateRequest { nickname }` — 닉네임만 받는다
- `PATCH /users/me/profile-image`, `/users/me/avatar`, `/users/me/password`, `/users/me/settings` — 아이디는 없다
- 아이디를 바꾸는 엔드포인트는 없다

즉 지금은 프론트에서 만들 수 없다. 서버에 API 가 생겨야 한다.

## 요청하는 API

```
PATCH /users/me/username
Authorization: Bearer {accessToken}

{ "username": "newhandle" }
```

### 응답

성공 시 `200` 과 함께 갱신된 사용자(`UserResponse`, `GET /users/me` 와 같은 모양)를 주면
앱이 화면을 바로 갱신할 수 있다.

### 실패

| 상황 | 상태 | errorCode |
|---|---|---|
| 이미 쓰는 아이디 | 409 | `USERNAME_DUPLICATED` |
| 형식 위반 | 400 | (기존 검증 규칙과 동일하게) |
| 변경 가능 횟수/기간 초과 | 429 또는 400 | 예: `USERNAME_CHANGE_TOO_SOON` |

`errorCode` 는 가입 때 쓰는 값과 같은 체계로 주면 앱이 이미 가진 처리 로직을 그대로 쓴다.

### 확인하고 싶은 것

1. 아이디 형식 규칙(길이·허용 문자)이 가입 때와 같은지
2. 변경 횟수나 주기를 제한할 것인지 (예: 30일에 한 번)
3. 아이디가 바뀌어도 기존 초대·검색(`GET /users/search`)이 끊기지 않는지

중복 확인은 이미 있는 `GET /auth/check-username` 을 그대로 쓸 수 있으면 좋겠다.
로그인한 사용자가 자기 아이디를 그대로 넣었을 때 `available: false` 로 나오는지도 알려주면,
앱에서 "지금 아이디와 같아요" 안내를 따로 넣겠다.

## 프론트 작업 범위 (API 가 나오면)

- `src/api/userApi.ts` 에 `updateUsername(username)` 추가
- 마이페이지(프로필 탭 / 설정)에 아이디 수정 입력과 중복 확인 붙이기
- 저장 성공 시 `me` 갱신

API 가 없는 동안에는 아무것도 바꾸지 않았다. 프론트에서만 바뀐 것처럼 보이게 하지 않는다.
