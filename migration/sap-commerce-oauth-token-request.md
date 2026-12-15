# SAP Commerce OAuth 토큰 취득 요청 정리 (2211 JDK21)

- 작성일: 2026-12-15
- 범위: `/authorizationserver/oauth/token`에 토큰을 요청했는데 로그인 페이지 HTML이 돌아오는 원인, JDK 21에서 지원하는 flow(password grant는 지원하지 않음), 올바른 요청 방식(POST + form body), 그 근거가 되는 문서
- 주의: SAP Commerce Cloud 2211의 **JDK 21용 OAuth**를 기준으로 정리했다. JDK 17용 OAuth는 지원 flow가 다르므로 "OAuth2 (JDK 17)" 문서를 볼 것.

## 1. 현상

`https://localhost:9002/authorizationserver/oauth/token`에 아래 값을 **query param**으로 붙여 요청했더니, 토큰 JSON 대신 **로그인 페이지 HTML**이 돌아왔다.

```
client_id=occ_client
client_secret=secret
grant_type=password
username=aaa@hybris.com
password=********
```

## 2. 결론

원인은 두 가지이다.

1. **JDK 21에서는 password grant(`grant_type=password`)를 지원하지 않는다.** 요청 방식을 고쳐도 이 grant로는 토큰을 받을 수 없다.
2. **GET 또는 query param으로 보냈다.** 토큰 엔드포인트는 POST + form body만 처리한다. 그래서 요청이 토큰 엔드포인트의 필터에 걸리지 않았고, 로그인 페이지로 리다이렉트되었다.

따라서 목적에 맞는 flow로 바꿔야 한다(4장 참고).

## 3. JDK 21에서 지원하는 flow

SAP Help Portal의 "Flows" 페이지(6.1 참고)에 정리된 내용이다.

| 클라이언트 종류 | 지원 flow |
|---|---|
| confidential client (secret이 있는 클라이언트) | authorization code, authorization code + PKCE, refresh token, client credentials, custom SAML token |
| public client | authorization code + PKCE, refresh token, custom SAML token |

> 페이지 원문: "The password flow and implicit flows aren't supported."

## 4. 목적별 토큰 취득 방법

### 4.1 애플리케이션 토큰 (사용자 없음): client credentials flow

사용자 로그인 없이, 클라이언트 자신의 자격 정보로 토큰을 받는다. `occ_client`의 `authorizedGrantTypes`에 `client_credentials`가 들어 있어야 한다.

PowerShell에서는 `curl.exe`를 사용한다. `-k`는 로컬의 자체 서명 인증서를 허용하는 옵션이다.

client 정보를 Basic 인증으로 보내는 방식(`client_secret_basic`)이다. 공식 예시도 이 방식이다.

```powershell
curl.exe -k -X POST "https://localhost:9002/authorizationserver/oauth/token" -u "occ_client:secret" -H "Content-Type: application/x-www-form-urlencoded" --data-urlencode "grant_type=client_credentials"
```

client 정보를 body에 넣는 방식(`client_secret_post`)이다.

```powershell
curl.exe -k -X POST "https://localhost:9002/authorizationserver/oauth/token" -H "Content-Type: application/x-www-form-urlencoded" --data-urlencode "client_id=occ_client" --data-urlencode "client_secret=secret" --data-urlencode "grant_type=client_credentials"
```

- 필요하면 `scope` 파라미터를 추가한다.
- Postman을 쓴다면 Params 탭이 아니라 **Body 탭 → `x-www-form-urlencoded`**에 값을 넣는다.
- 성공하면 `access_token`, `token_type`, `expires_in` 등이 들어 있는 JSON이 돌아온다.

### 4.2 사용자 토큰 (사용자로 로그인): authorization code flow (+ PKCE)

password grant 대신 이 flow를 쓴다.

1. 브라우저로 `https://localhost:9002/authorizationserver/oauth/authorize`에 이동한다. 이때 `client_id`, `response_type=code`, `redirect_uri` 등을 붙인다.
2. **로그인 페이지가 나오는 것이 정상이다.** 사용자(예: `aaa@hybris.com`)로 로그인한다.
3. 로그인하면 `redirect_uri`로 `code`가 전달된다.
4. 그 `code`를 토큰 엔드포인트에 POST(form body, `grant_type=authorization_code`)로 보내 토큰과 교환한다.

자세한 파라미터는 같은 목차의 "Authorization Code Flow" 페이지를 볼 것. public client라면 PKCE가 필요하다.

## 5. 그래도 안 될 때 확인할 것

1. **OAuthClientDetails 데이터** (Backoffice: System → OAuth → OAuth Clients)
   - `occ_client`가 실제로 존재하는지 확인한다.
   - `authorizedGrantTypes`에 사용할 grant(`client_credentials` 또는 `authorization_code`)가 들어 있는지 확인한다.
   - `clientSecret`이 맞는지 확인한다. 저장 방식(인코딩 여부)도 함께 본다.
   - authorization code flow라면 `registeredRedirectUri`가 요청의 `redirect_uri`와 맞는지 확인한다.
2. **사용자 계정** (authorization code flow의 경우)
   - 사용자가 존재하는지, 비밀번호가 맞는지, `loginDisabled`가 아닌지 확인한다.
3. **extension 구성**
   - `localextensions.xml`에 `oauth2` extension이 있는지 확인한다.
   - hAC의 Platform → Extensions에서 `/authorizationserver` 웹 경로가 올라와 있는지 확인한다.

오류가 계속되면 응답의 HTTP 상태 코드와 JSON의 `error`, `error_description`을 보고 원인을 좁힌다. 지원하지 않는 grant라면 보통 `unsupported_grant_type`이 돌아온다.

## 6. 근거 문서

### 6.1 SAP Help Portal (SAP Commerce Cloud 2211, OAuth Support (JDK 21))

목차 위치: Platform, Services, and Utilities → Platform → Platform Implementation → **OAuth Support (JDK 21)**

| 페이지 | 내용 |
|---|---|
| [Flows](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/aa417173fe4a4ba5a473c93eb730a417/f760377b89f54201b9c6158f13a606f8.html?locale=en-US&version=v2211) | 지원하는 flow 목록. password flow와 implicit flow는 지원하지 않는다. |
| [Authorization Server](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/aa417173fe4a4ba5a473c93eb730a417/c09682f2f14c4172932450f4d32a9e87.html?locale=en-US&version=v2211) | Spring Security 기반. 토큰 엔드포인트는 `/authorizationserver/oauth/token`이고, client 인증 방식은 `client_secret_basic`, `client_secret_post`. authorize, jwks, userinfo, revoke, introspect 엔드포인트도 있다. |
| [Client Credentials Flow](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/aa417173fe4a4ba5a473c93eb730a417/e1c22fc10305494b9fc6ece0bec93327.html?locale=en-US&version=v2211) | POST + `application/x-www-form-urlencoded` + body에 `grant_type=client_credentials` + Basic 인증의 curl 예시. |

> 주의: Help Portal에서 "application token"으로 검색하면 SAP BTP(SaaS Provisioning service)나 Search Service(IAS)의 페이지가 먼저 나온다. 이 페이지들은 토큰을 발급하는 서버가 Commerce의 `/authorizationserver`가 아니므로 참고하지 않는다.

### 6.2 RFC 6749 (OAuth 2.0): "form 방식"의 근거

https://www.rfc-editor.org/rfc/rfc6749

"form 방식"은 SAP 고유 규칙이 아니라 OAuth 2.0 표준의 규칙이다. 여기서 "form"이란 HTML `<form>`이 POST할 때 쓰는 `application/x-www-form-urlencoded` 형식을 말한다. 즉 `key=value&key2=value2` 문자열을 URL 뒤가 아니라 **요청 body**에 넣는 방식이다.

| 절 | 내용 |
|---|---|
| 3.2 Token Endpoint | 토큰 요청은 반드시 HTTP POST로 보내야 한다. |
| 4.4.2 Access Token Request (client credentials) | `grant_type=client_credentials`를 `application/x-www-form-urlencoded` 형식으로 요청 body에 넣는다. |
| 2.3.1 Client Password | `client_id` / `client_secret`은 HTTP Basic 인증이 기본이다. body에 넣는 것도 허용하지만 권장하지 않는다. |
| 부록 B | `application/x-www-form-urlencoded`의 인코딩 규칙 |

### 6.3 Spring Authorization Server

- 토큰 엔드포인트 필터(`OAuth2TokenEndpointFilter`)는 기본적으로 **POST 요청만** 처리한다.
- GET 요청은 이 필터에 걸리지 않고 다음 보안 체인으로 넘어가서 로그인 페이지로 리다이렉트된다(1장의 현상).
- 문서: https://docs.spring.io/spring-authorization-server/reference/protocol-endpoints.html (OAuth2 Token Endpoint 항목)
