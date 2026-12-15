# SAP Commerce OAuth 토큰 취득 요청 정리 (2211 JDK21)

- 작성일: 2026-12-15
- 범위: `/authorizationserver/oauth/token`에 토큰을 요청했는데 로그인 페이지 HTML이 돌아오는 원인, JDK 21에서 지원하는 flow(password grant는 지원하지 않음), 올바른 요청 방식(POST + form body), client credentials / authorization code(+PKCE) / refresh token / custom SAML token flow의 요청 방법, 그 근거가 되는 문서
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
   - SAP Help의 "Authorization Code Flow" 페이지에도 명시되어 있다. 원문: "In Spring 6, parameters can only be transmitted in request-body and must not be included in request URIs."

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

password grant 대신 이 flow를 쓴다. SAP Help의 "Authorization Code Flow" 페이지(6.1 참고)를 바탕으로 정리했다.

흐름은 두 단계이다.

1. **authorization code 받기**: 브라우저로 authorize 엔드포인트에 가서 사용자로 로그인한다. 이때 **로그인 페이지가 나오는 것이 정상이다.** 로그인하면 `redirect_uri`로 `code`가 전달된다.
2. **토큰으로 교환**: 받은 `code`를 토큰 엔드포인트에 POST(form body)로 보내서 access token(필요하면 refresh token까지)을 받는다.

#### 4.2.1 PKCE는 기본으로 켜져 있다

- PKCE는 **기본적으로 모든 클라이언트에 활성화**되어 있다. 따라서 confidential client(`occ_client`처럼 secret이 있는 클라이언트)라도 기본 설정에서는 PKCE가 필요하다.
- public client는 PKCE가 항상 필수이다.
- 클라이언트별 설정은 OAuthClientDetails의 `requireProofKey`로 바꾼다. `true`면 PKCE 필수, `false`면 선택이다.
- 지원하는 code challenge 방식은 **`S256`뿐**이다.

#### 4.2.2 code verifier와 code challenge 만들기

- code verifier: 기본 설정에서 43~128자의 임의 문자열이다. 길이는 아래 property로 바꿀 수 있다.
  - `authserver.authorizationCode.pkce.codeVerifier.length.min` (기본 43)
  - `authserver.authorizationCode.pkce.codeVerifier.length.max` (기본 128)
- code challenge: `BASE64URL-ENCODE(SHA256(ASCII(code_verifier)))`

PowerShell에서 만드는 예시이다(verifier와 challenge 모두 43자가 된다).

```powershell
$bytes = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes); $verifier = [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+','-').Replace('/','_'); $hash = [Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::ASCII.GetBytes($verifier)); $challenge = [Convert]::ToBase64String($hash).TrimEnd('=').Replace('+','-').Replace('/','_'); "verifier=$verifier"; "challenge=$challenge"
```

#### 4.2.3 1단계: authorization code 요청 (브라우저)

```
https://localhost:9002/authorizationserver/oauth/authorize?client_id=occ_client&response_type=code&code_challenge=<code_challenge>&code_challenge_method=S256
```

이 요청은 브라우저로 여는 GET이라 query param을 쓴다(토큰 엔드포인트와 다르다). 추가할 수 있는 파라미터는 다음과 같다.

| 파라미터 | 설명 |
|---|---|
| `state` | CSRF(사이트 간 요청 위조) 방지용 값 |
| `scope` | 요청할 권한 범위 |
| `redirect_uri` | 인증 후 돌아갈 URI. OAuthClientDetails에 등록된 값과 맞아야 한다. |
| `code_challenge` | 4.2.2에서 만든 challenge (PKCE 사용 시) |
| `code_challenge_method` | `S256` (PKCE 사용 시) |

로그인에 성공하면 `redirect_uri?code=<authorization-code>` 형태로 리다이렉트된다. 이 `code` 값을 다음 단계에서 쓴다.

#### 4.2.4 2단계: 토큰 요청 (POST + form body)

```powershell
curl.exe -k -X POST "https://localhost:9002/authorizationserver/oauth/token" -u "occ_client:secret" -H "Content-Type: application/x-www-form-urlencoded" --data-urlencode "grant_type=authorization_code" --data-urlencode "code=<authorization-code>" --data-urlencode "code_verifier=<code_verifier>"
```

- PKCE를 쓰면 `code_verifier`가 필수이다. 1단계의 `code_challenge`가 이 verifier로 만든 값일 때만 토큰이 발급된다.
- PKCE를 쓰지 않는 클라이언트(`requireProofKey=false`)라면 `code_verifier`를 빼면 된다.
- 1단계에서 `redirect_uri`를 보냈다면, 표준(RFC 6749 4.1.3)에 따라 이 요청에도 같은 `redirect_uri`를 넣는다.

#### 4.2.5 JSESSIONID 쿠키 주의

- authorization code를 받는 동안 authorization server는 서버 쪽 세션으로 상태를 유지한다.
- 그래서 authorize 요청 때 받은 **`JSESSIONID` 쿠키가 이후 요청에 계속 포함되어야 한다.** 쿠키가 빠지면 flow가 실패한다.
- 브라우저나 HTTP 클라이언트 라이브러리는 보통 쿠키를 자동으로 처리한다. 쿠키 저장이 켜져 있는지, 요청 사이에 쿠키가 버려지지 않는지 확인한다.
- 로그인 화면이 반복해서 나오거나 flow가 중간에 끊기면 먼저 이 부분을 의심한다.

### 4.3 토큰 갱신: refresh token flow

access token이 만료되었을 때, 사용자가 다시 로그인하지 않고 새 access token을 받는 방법이다. SAP Help의 "Refresh Token Flow" 페이지(6.1 참고)를 바탕으로 정리했다.

- refresh token은 4.2의 authorization code flow에서 토큰을 받을 때 함께 발급된다.
- 요청 형식은 다른 flow와 같다. POST + form body이고, client 정보는 Basic 인증으로 보낸다.

```powershell
curl.exe -k -X POST "https://localhost:9002/authorizationserver/oauth/token" -u "occ_client:secret" -H "Content-Type: application/x-www-form-urlencoded" --data-urlencode "grant_type=refresh_token" --data-urlencode "refresh_token=<refresh-token>"
```

- 응답으로 새 access token이 돌아온다. 설정에 따라 새 refresh token도 함께 돌아올 수 있다. 새 refresh token이 돌아오면 다음 갱신에는 그 값을 쓴다.
- client credentials flow(4.1)로 받은 토큰은 사용자가 없으므로, 만료되면 같은 요청으로 다시 받으면 된다.

### 4.4 SAML SSO 로그인 후 토큰 받기: custom SAML token flow

SAML SSO로 로그인한 사용자의 토큰을 받는 SAP Commerce 고유의 grant(`grant_type=saml_token`)이다. SAP Help의 "Custom SAML Token Flow" 페이지(6.1 참고)를 바탕으로 정리했다.

- SSO 인증 중에 `samlsinglesignon` extension이 발급한 **login token**을 access token으로 교환한다.
- public client와 confidential client 모두에 설정할 수 있다.
- SAML SSO를 쓰지 않는 환경이라면 이 flow는 쓰지 않는다. 사용자 토큰은 4.2의 authorization code flow로 받는다.

#### 4.4.1 전제 조건

- `samlsinglesignon` extension이 구성에 들어 있어야 한다.
- OAuth 클라이언트의 `authorizedGrantTypes`에 SAML token flow(`saml_token`)가 들어 있어야 한다.

#### 4.4.2 발급되는 토큰

- access token
- refresh token: 클라이언트의 `authorizedGrantTypes`에 `refresh_token`이 들어 있을 때만 발급된다.

#### 4.4.3 요청 형식

토큰 엔드포인트는 다른 flow와 같다(`/authorizationserver/oauth/token`, POST + form body).

| 파라미터 | 필수 | 설명 |
|---|---|---|
| `grant_type` | 필수 | `saml_token` |
| `client_id` | 필수 | 클라이언트 ID |
| `client_secret` | confidential client만 필수 | 클라이언트 secret |
| `scope` | 선택 | 여러 개는 공백으로 구분 |

**login token은 파라미터가 아니라 쿠키로 보낸다.** body나 query string에 넣으면 동작하지 않는다.

```powershell
curl.exe -k -X POST "https://localhost:9002/authorizationserver/oauth/token" -H "Content-Type: application/x-www-form-urlencoded" --data-urlencode "grant_type=saml_token" --data-urlencode "client_id=<client_id>" --data-urlencode "client_secret=<client_secret>" --cookie "LoginToken=<login_token_value>"
```

#### 4.4.4 주의

- 쿠키 이름은 `sso.cookie.name` property의 값과 같아야 한다(기본 `LoginToken`).
- `LoginToken` 쿠키는 유효 기간이 짧다. `sso.cookie.max.age` property로 정하고, 기본은 **60초**이다. SAML 인증이 끝나면 **바로** 토큰 교환을 해야 한다.

## 5. 그래도 안 될 때 확인할 것

1. **OAuthClientDetails 데이터** (Backoffice: System → OAuth → OAuth Clients)
   - `occ_client`가 실제로 존재하는지 확인한다.
   - `authorizedGrantTypes`에 사용할 grant(`client_credentials`, `authorization_code`, SAML SSO라면 `saml_token`, 갱신을 쓴다면 `refresh_token`)가 들어 있는지 확인한다.
   - `clientSecret`이 맞는지 확인한다. 저장 방식(인코딩 여부)도 함께 본다.
   - authorization code flow라면 `registeredRedirectUri`가 요청의 `redirect_uri`와 맞는지 확인한다.
   - authorization code flow라면 `requireProofKey` 값을 확인한다. `true`(기본)면 `code_challenge`와 `code_verifier`가 필요하다.
2. **사용자 계정과 세션** (authorization code flow의 경우)
   - 사용자가 존재하는지, 비밀번호가 맞는지, `loginDisabled`가 아닌지 확인한다.
   - `JSESSIONID` 쿠키가 요청 사이에 유지되는지 확인한다(4.2.5).
   - 로그인 세션은 `authorizationserver.session.timeout`(기본 300초) 안에 끝내야 한다. 이 값은 로그인·동의 단계에만 적용되고, 토큰 유효 기간과는 관계없다.
3. **SAML token flow의 경우**
   - `samlsinglesignon` extension이 들어 있는지 확인한다.
   - login token을 쿠키로 보냈는지, 쿠키 이름이 `sso.cookie.name`과 맞는지 확인한다.
   - SAML 인증 후 `sso.cookie.max.age`(기본 60초)가 지나지 않았는지 확인한다.
4. **extension 구성**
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
| [Authorization Code Flow](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/aa417173fe4a4ba5a473c93eb730a417/a1a1a3e5f5224ff9b1ac615c27fe46b3.html?locale=en-US&version=v2211) | authorize 요청과 토큰 요청의 예시. PKCE는 기본 활성화(`requireProofKey`), `S256`만 지원, code verifier 길이 property, JSESSIONID 쿠키 유지 필요. Spring 6에서는 토큰 요청 파라미터를 URI가 아니라 body로만 보내야 한다고 명시. |
| [Refresh Token Flow](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/aa417173fe4a4ba5a473c93eb730a417/f36f7fc0cc254ac2844f9a003002d04f.html?locale=en-US&version=v2211) | 사용자 재인증 없이 새 access token을 받는 방법. POST + form body에 `grant_type=refresh_token`, `refresh_token` + Basic 인증의 curl 예시. |
| [Custom SAML Token Flow](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/aa417173fe4a4ba5a473c93eb730a417/6c136210f06946a3b8b8771d32bb1c08.html?locale=en-US&version=v2211) | `samlsinglesignon` extension이 발급한 login token을 access token으로 교환하는 SAP 고유 grant(`saml_token`). login token은 쿠키(`sso.cookie.name`, 기본 `LoginToken`)로만 보내고, 유효 기간은 `sso.cookie.max.age`(기본 60초). |

> 주의: Help Portal에서 "application token"으로 검색하면 SAP BTP(SaaS Provisioning service)나 Search Service(IAS)의 페이지가 먼저 나온다. 이 페이지들은 토큰을 발급하는 서버가 Commerce의 `/authorizationserver`가 아니므로 참고하지 않는다.

### 6.2 RFC 6749 (OAuth 2.0): "form 방식"의 근거

https://www.rfc-editor.org/rfc/rfc6749

"form 방식"은 SAP 고유 규칙이 아니라 OAuth 2.0 표준의 규칙이다. 여기서 "form"이란 HTML `<form>`이 POST할 때 쓰는 `application/x-www-form-urlencoded` 형식을 말한다. 즉 `key=value&key2=value2` 문자열을 URL 뒤가 아니라 **요청 body**에 넣는 방식이다.

| 절 | 내용 |
|---|---|
| 3.2 Token Endpoint | 토큰 요청은 반드시 HTTP POST로 보내야 한다. |
| 4.1.3 Access Token Request (authorization code) | `grant_type=authorization_code`, `code`, (보냈다면) `redirect_uri`를 form 형식으로 body에 넣는다. |
| 4.4.2 Access Token Request (client credentials) | `grant_type=client_credentials`를 `application/x-www-form-urlencoded` 형식으로 요청 body에 넣는다. |
| 6 Refreshing an Access Token | `grant_type=refresh_token`, `refresh_token`을 form 형식으로 body에 넣는다. 새 refresh token이 함께 발급될 수 있다. |
| 2.3.1 Client Password | `client_id` / `client_secret`은 HTTP Basic 인증이 기본이다. body에 넣는 것도 허용하지만 권장하지 않는다. |
| 부록 B | `application/x-www-form-urlencoded`의 인코딩 규칙 |

### 6.3 Spring Authorization Server

- 토큰 엔드포인트 필터(`OAuth2TokenEndpointFilter`)는 기본적으로 **POST 요청만** 처리한다.
- GET 요청은 이 필터에 걸리지 않고 다음 보안 체인으로 넘어가서 로그인 페이지로 리다이렉트된다(1장의 현상).
- 문서: https://docs.spring.io/spring-authorization-server/reference/protocol-endpoints.html (OAuth2 Token Endpoint 항목)
