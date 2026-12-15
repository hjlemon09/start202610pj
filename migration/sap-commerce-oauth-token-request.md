# SAP Commerce OAuth 토큰 취득 요청 정리 (2211 JDK21)

- 작성일: 2026-12-15
- 범위: `/authorizationserver/oauth/token`에 토큰을 요청했는데 로그인 페이지 HTML이 돌아오는 원인, 올바른 요청 방식(POST + form body), 그 근거가 되는 문서
- 주의: 일반적인 SAP Commerce / Spring 동작을 정리한 것이다. password grant 지원 여부 등은 사용 중인 패치 버전의 릴리스 노트로 확인할 것.

## 1. 현상

`https://localhost:9002/authorizationserver/oauth/token`에 아래 값을 **query param**으로 붙여 요청했더니, 토큰 JSON 대신 **로그인 페이지 HTML**이 돌아왔다.

```
client_id=occ_client
client_secret=secret
grant_type=password
username=aaa@hybris.com
password=********
```

> 파라미터 이름 오타(`passwlrd` 등)도 확인할 것. 다만 오타는 로그인 페이지가 아니라 `invalid_request` 같은 JSON 오류를 낸다.

## 2. 원인: GET 또는 query param으로 보냄

토큰 엔드포인트는 **POST + `Content-Type: application/x-www-form-urlencoded` + 값은 요청 body**로 보내야 한다.

- GET(브라우저 주소창 등)으로 보내면 토큰 엔드포인트의 필터에 걸리지 않는다. 그러면 요청이 일반 보안 체인으로 넘어가고, 인증이 안 된 요청으로 처리되어 `/authorizationserver/login`으로 리다이렉트된다. 로그인 페이지 HTML이 돌아오는 이유가 이것이다.
- 2211 JDK21 계열은 Spring Security 6 기반이다. POST라도 **query string 파라미터는 무시하고 form body만 읽는** 경우가 있으므로, URL 뒤에 `?client_id=...`를 붙이는 방식은 피한다.

## 3. 올바른 요청 예시

PowerShell에서는 `curl.exe`를 사용한다. `-k`는 로컬의 자체 서명 인증서를 허용하는 옵션이다.

### 3.1 client 정보를 body에 넣는 방식

```powershell
curl.exe -k -X POST "https://localhost:9002/authorizationserver/oauth/token" -H "Content-Type: application/x-www-form-urlencoded" --data-urlencode "client_id=occ_client" --data-urlencode "client_secret=secret" --data-urlencode "grant_type=password" --data-urlencode "username=aaa@hybris.com" --data-urlencode "password=<비밀번호>"
```

### 3.2 client 정보를 Basic 인증으로 보내는 방식

```powershell
curl.exe -k -X POST "https://localhost:9002/authorizationserver/oauth/token" -u "occ_client:secret" -H "Content-Type: application/x-www-form-urlencoded" --data-urlencode "grant_type=password" --data-urlencode "username=aaa@hybris.com" --data-urlencode "password=<비밀번호>"
```

### 3.3 Postman의 경우

Params 탭이 아니라 **Body 탭 → `x-www-form-urlencoded`**에 값을 넣는다.

성공하면 `access_token`, `token_type`, `expires_in` 등이 들어 있는 JSON이 돌아온다.

## 4. POST로 바꿔도 안 될 때 확인할 것

1. **OAuthClientDetails 데이터** (Backoffice: System → OAuth → OAuth Clients)
   - `occ_client`가 실제로 존재하는지 확인한다.
   - `authorizedGrantTypes`에 `password`가 들어 있는지 확인한다.
   - `clientSecret`이 맞는지 확인한다. 저장 방식(인코딩 여부)도 함께 본다.
   - 클라이언트 인증 방식이 Basic(3.2)인지 body(3.1)인지 확인한다.
2. **password grant 지원 여부**
   - 최신 Spring Authorization Server는 표준적으로 password grant를 지원하지 않는다.
   - 사용 중인 2211 JDK21 패치 레벨에서 SAP가 password grant를 지원하는지 릴리스 노트로 확인한다.
   - 지원하지 않는 grant라면 보통 `unsupported_grant_type` JSON 오류가 돌아온다.
3. **사용자 계정**
   - `username`의 사용자가 존재하는지, 비밀번호가 맞는지, `loginDisabled`가 아닌지 확인한다.
   - OCC 고객이라면 해당 사이트의 고객이어야 한다.
4. **extension 구성**
   - `localextensions.xml`에 `oauth2` extension이 있는지 확인한다.
   - hAC의 Platform → Extensions에서 `/authorizationserver` 웹 경로가 올라와 있는지 확인한다.

오류가 계속되면 응답의 HTTP 상태 코드와 JSON의 `error`, `error_description`을 보고 원인을 좁힌다.

## 5. "form 방식"의 근거

"form 방식"은 SAP 고유 규칙이 아니라 **OAuth 2.0 표준(RFC 6749)**의 규칙이다. SAP Commerce의 authorizationserver가 쓰는 Spring 구현도 이를 따른다.

여기서 "form"이란 HTML `<form>`이 POST할 때 쓰는 `application/x-www-form-urlencoded` 형식을 말한다. 즉 `key=value&key2=value2` 문자열을 URL 뒤가 아니라 **요청 body**에 넣는 방식이다.

### 5.1 RFC 6749 (OAuth 2.0)

https://www.rfc-editor.org/rfc/rfc6749

| 절 | 내용 |
|---|---|
| 3.2 Token Endpoint | 토큰 요청은 반드시 HTTP POST로 보내야 한다. |
| 4.3.2 Access Token Request (password grant) | `grant_type=password`, `username`, `password`를 `application/x-www-form-urlencoded` 형식(UTF-8)으로 요청 body에 넣는다. |
| 2.3.1 Client Password | `client_id` / `client_secret`은 HTTP Basic 인증이 기본이다. body에 넣는 것도 허용하지만 권장하지 않는다. |
| 부록 B | `application/x-www-form-urlencoded`의 인코딩 규칙 |

### 5.2 Spring Authorization Server

- 토큰 엔드포인트 필터(`OAuth2TokenEndpointFilter`)는 기본적으로 **POST 요청만** 처리한다. SAP에서는 이 엔드포인트가 `/authorizationserver/oauth/token`으로 매핑된다.
- GET 요청은 이 필터에 걸리지 않고 다음 보안 체인으로 넘어가서 로그인 페이지로 리다이렉트된다(2장의 현상).
- 문서: https://docs.spring.io/spring-authorization-server/reference/protocol-endpoints.html (OAuth2 Token Endpoint 항목)

### 5.3 SAP 문서

SAP Help Portal의 SAP Commerce OAuth 관련 페이지에서 "OAuth 2.0 Token Endpoint" 또는 "Obtaining an Access Token"으로 검색하면, `POST`와 `Content-Type: application/x-www-form-urlencoded`를 쓰는 예제가 나온다. 규칙 자체의 근거는 RFC 6749이다.
