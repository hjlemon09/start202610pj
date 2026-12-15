# SAP Commerce OAuth 토큰 취득 요청 정리 (2211 JDK21)

- 작성일: 2026-12-15
- 범위: `/authorizationserver/oauth/token`에 토큰을 요청했는데 로그인 페이지 HTML이 돌아오는 원인, JDK 21에서 지원하는 flow(password grant는 지원하지 않음), 올바른 요청 방식(POST + form body), client credentials / authorization code(+PKCE) / refresh token / custom SAML token flow의 요청 방법, OAuth 클라이언트(OAuthClientDetails) 설정과 검증 조건, 받은 토큰으로 OCC API를 호출할 때의 401 / 403, 고객 관리자 직원 계정을 ImpEx로 만들 때의 password encoding(`pbkdf2` 대신 `argon2`), 그 근거가 되는 문서
- 주의: SAP Commerce Cloud 2211의 **JDK 21용 OAuth**를 기준으로 정리했다. JDK 17용 OAuth는 지원 flow가 다르므로 "OAuth2 (JDK 17)" 문서를 볼 것.
- 출처 표시: **[출처: Claude]**가 붙은 부분은 SAP 문서 등에서 확인하지 않고, 작성을 도운 AI(Claude)의 지식이나 추론으로 적은 내용이다. 표시가 없는 부분은 6장의 근거 문서나 실제로 시험한 결과에 바탕을 둔다. 표시된 부분은 실제 환경에서 확인한 뒤에 쓸 것.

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
2. **GET 또는 query param으로 보냈다.** 토큰 엔드포인트는 POST + form body만 처리한다. 그래서 요청이 토큰 엔드포인트의 필터에 걸리지 않았고, 로그인 페이지로 리다이렉트되었다(리다이렉트가 일어나는 구조의 설명 **[출처: Claude]**).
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
- Postman을 쓴다면 Params 탭이 아니라 **Body 탭 → `x-www-form-urlencoded`**에 값을 넣는다. **[출처: Claude]**
- 성공하면 `access_token`, `token_type`, `expires_in` 등이 들어 있는 JSON이 돌아온다.

#### 4.1.1 Advanced REST Client 설정 예시 (실제로 토큰 취득에 성공한 설정)

| 항목 | 값 |
|---|---|
| Method | `POST` |
| URL | `https://localhost:9002/authorizationserver/oauth/token` |
| Headers 탭 | `Content-Type: application/x-www-form-urlencoded` |
| Body 탭 | `application/x-www-form-urlencoded`을 선택하고 아래 값을 입력 |

| Body 이름 | 값 |
|---|---|
| `client_id` | `occ_client` |
| `client_secret` | `occ_client`에 설정된 secret |
| `grant_type` | `client_credentials` |

응답 예시이다.

```json
{
  "access_token": "xxx...",
  "token_type": "Bearer",
  "expires_in": 3599
}
```

| 항목 | 의미 |
|---|---|
| `access_token` | API를 호출할 때 쓰는 토큰 |
| `token_type: Bearer` | API 요청 헤더에 `Authorization: Bearer <access_token>` 형태로 붙인다. |
| `expires_in: 3599` | 약 1시간 유효하다. 만료되면 같은 요청으로 다시 받는다. refresh token은 발급되지 않는다(실제 응답, RFC 6749 4.4.3). |

#### 4.1.2 애플리케이션 토큰으로 할 수 있는 것과 없는 것

- client credentials로 받은 토큰은 **사용자 없이 발급된 애플리케이션 토큰**이다.
- 익명이나 클라이언트 권한으로 쓸 수 있는 OCC API(상품 조회, 고객 등록 등)에는 쓸 수 있다. **[출처: Claude]**
- **특정 사용자로 로그인해야 하는 API**(`/users/current/...`, 장바구니, 주문 조회 등)는 403이 날 수 있다. 그런 API에는 4.2의 authorization code flow로 받은 사용자 토큰이 필요하다. 실제 사례는 4.6을 볼 것.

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

PowerShell에서 만드는 예시이다(verifier와 challenge 모두 43자가 된다). **[출처: Claude]** 길이는 실행해서 확인했지만, 이 값으로 실제 서버에 요청해 보지는 않았다.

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
- 로그인 화면이 반복해서 나오거나 flow가 중간에 끊기면 먼저 이 부분을 의심한다. **[출처: Claude]**

### 4.3 토큰 갱신: refresh token flow

access token이 만료되었을 때, 사용자가 다시 로그인하지 않고 새 access token을 받는 방법이다. SAP Help의 "Refresh Token Flow" 페이지(6.1 참고)를 바탕으로 정리했다.

- refresh token은 4.2의 authorization code flow에서 토큰을 받을 때 함께 발급될 수 있다("Authorization Code Flow" 페이지에 "access or access and refresh tokens"라고 되어 있다). 클라이언트에 `refresh_token` grant가 필요하다고 보는 것은 **[출처: Claude]**
- 요청 형식은 다른 flow와 같다. POST + form body이고, client 정보는 Basic 인증으로 보낸다.

```powershell
curl.exe -k -X POST "https://localhost:9002/authorizationserver/oauth/token" -u "occ_client:secret" -H "Content-Type: application/x-www-form-urlencoded" --data-urlencode "grant_type=refresh_token" --data-urlencode "refresh_token=<refresh-token>"
```

- 응답으로 새 access token이 돌아온다. 새 refresh token도 함께 돌아올 수 있다(RFC 6749 6절). 새 refresh token이 돌아오면 다음 갱신에는 그 값을 쓴다.
- client credentials flow(4.1)로 받은 토큰은 만료되면 같은 요청으로 다시 받으면 된다. **[출처: Claude]**

### 4.4 SAML SSO 로그인 후 토큰 받기: custom SAML token flow

SAML SSO로 로그인한 사용자의 토큰을 받는 SAP Commerce 고유의 grant(`grant_type=saml_token`)이다. SAP Help의 "Custom SAML Token Flow" 페이지(6.1 참고)를 바탕으로 정리했다.

- SSO 인증 중에 `samlsinglesignon` extension이 발급한 **login token**을 access token으로 교환한다.
- public client와 confidential client 모두에 설정할 수 있다.
- SAML SSO를 쓰지 않는 환경이라면 이 flow는 쓰지 않는다. 사용자 토큰은 4.2의 authorization code flow로 받는다. **[출처: Claude]**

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

### 4.5 OAuth 클라이언트 설정 (OAuthClientDetails)

4.1~4.4의 flow를 쓰려면 클라이언트(OAuthClientDetails)가 맞게 설정되어 있어야 한다. SAP Help의 "Client Configuration" 페이지(6.1 참고)를 바탕으로 정리했다.

#### 4.5.1 confidential client와 public client

| 종류 | 설정 | 설명 |
|---|---|---|
| confidential client | `public=false` (기본) | client secret이 필요하다. 예: 서버 쪽 애플리케이션처럼 secret을 안전하게 보관할 수 있는 클라이언트 **[출처: Claude]** |
| public client | `public=true` | secret을 가질 수 없다. 예: 브라우저의 SPA, 모바일 앱처럼 secret을 보관할 수 없는 클라이언트 **[출처: Claude]** |

#### 4.5.2 PKCE (`requireProofKey`)

- `true`: 모든 authorization code 요청에 PKCE가 필수이다.
- `false`: PKCE가 선택이다.
- 지정하지 않으면 **`true`**이다.
- public client는 PKCE가 항상 필수이고, confidential client는 선택할 수 있다.

#### 4.5.3 redirect URI는 절대 URI만

- OAuth 사양에 따라, authorization code flow의 redirect URI는 **절대 URI**(`https://...`로 시작하는 전체 주소)여야 한다. 상대 URI는 허용되지 않는다.
- 클라이언트 설정에는 절대 URI만 등록한다.
- 절대 URI를 쓸 수 없는 사정이 있으면 아래 property로 검사를 끌 수 있다(기본 `true`).

```
authserver.authorizationCode.absolute.redirect.uri.check=false
```

> 이전 버전에서 상대 redirect URI로 등록한 클라이언트를 그대로 가져왔다면, JDK 21 환경에서 authorization code flow가 실패할 수 있다. 마이그레이션 때 확인할 것. **[출처: Claude]**

#### 4.5.4 클라이언트 검증 (`DefaultOAuthClientDetailsValidator`)

OAuthClientDetails를 만들거나 수정할 때마다 아래 조건을 검사한다. 하나라도 맞지 않으면 **`InterceptorException`**이 발생하고 저장되지 않는다. ImpEx로 클라이언트를 import할 때도 이 검사가 적용된다고 본다. **[출처: Claude]**

| 대상 | 조건 |
|---|---|
| 모든 클라이언트 | `authorizedGrantTypes`가 비어 있지 않다. |
| 모든 클라이언트 | authority가 하나 이상 지정되어 있다. |
| authorization code grant를 쓰는 클라이언트 | redirect URI가 하나 이상 등록되어 있다. |
| public client | secret이 없다. |
| public client | PKCE가 켜져 있다. |
| public client | client credentials grant가 없다. |
| confidential client | client secret이 있다. |
| 모든 클라이언트 | Spring이 쓰는 `RegisteredClient` 객체로 변환할 수 있다. (OAuthClientDetailsModel은 이 Spring 객체를 DB에 저장하는 형태이다.) |

**dry run 모드**: 아래 property를 설정하면 검사를 끌 수 있다. 이때는 예외 대신 경고 로그만 남는다(기본 `false`).

```
authserver.client.validation.dry.run=true
```

> 마이그레이션 중 기존 클라이언트 데이터가 검사에 걸려 import가 실패하면, dry run 모드로 경고 로그를 보고 고칠 곳을 찾는 데 쓸 수 있다. 문제를 고친 뒤에는 `false`로 되돌린다. **[출처: Claude]**

### 4.6 받은 토큰으로 OCC API 호출하기 (예: `GET /{baseSiteId}/users/{userId}`)

#### 4.6.1 토큰을 붙이는 방법

OCC API를 호출할 때는 받은 access token을 `Authorization` 헤더에 붙인다.

```powershell
curl.exe -k -H "Authorization: Bearer <access_token>" "https://localhost:9002/occ/v2/{baseSiteId}/users/{userId}"
```

헤더 형식은 RFC 6750 2.1(6.4.2)에 따른다. 아래 항목은 **[출처: Claude]**

- userId에 `@`가 들어 있으면 URL 안에서 `%40`으로 인코딩해 두면 안전하다(예: `testreviewer1%40hybris.com`).
- GET이므로 body는 필요 없다.
- Swagger UI에서는 화면 오른쪽 위의 **Authorize** 버튼에서 토큰을 설정한다. 파라미터만 넣고 보내면 토큰이 붙지 않는다.
- API Client에서는 Authorization 탭에서 Bearer 방식을 고르고 토큰을 넣는다.

#### 4.6.2 401과 403의 차이

| 응답 | 의미 | 원인 |
|---|---|---|
| `401 Full authentication is required to access this resource` | 인증 정보가 아예 없다. | `Authorization` 헤더 없이 보냈다(Swagger UI에서 Authorize를 하지 않은 경우 등). |
| `403 Access is denied` | 누구인지는 알지만 권한이 없다. | 토큰은 붙였지만, 그 토큰에 API가 요구하는 권한이 없다. |

#### 4.6.3 client credentials 토큰으로 `/users/{userId}`를 호출하면 403이 나는 이유

- client credentials로 받은 토큰(4.1)에는 사용자가 없고, 클라이언트(`occ_client` 등)에 설정된 authority만 들어 있다. 보통은 `ROLE_CLIENT` 정도이다. **[출처: Claude]**
- OCC의 `/users/{userId}` 같은 사용자 API는 일반적으로 아래 중 하나의 권한을 요구한다.
  - **고객 본인**으로 로그인한 토큰(`ROLE_CUSTOMERGROUP`)
  - **trusted client**의 토큰(`ROLE_TRUSTED_CLIENT`)
  - 고객 관리자 권한(`ROLE_CUSTOMERMANAGERGROUP`)
- 그래서 일반 클라이언트의 client credentials 토큰으로는 403이 난다.

> 위 권한 목록은 SAP Commerce 1905의 공개 Javadoc(6.4.1)으로 확인했다. 2211에서도 같은지는 사용 중인 버전의 `UsersController` 소스에 붙은 `@Secured`로 확인할 것.

#### 4.6.4 해결 방법 **[출처: Claude]**

| 방법 | 내용 | 주의 |
|---|---|---|
| A. 사용자 토큰을 받는다 (권장) | authorization code flow(+PKCE, 4.2)로 해당 고객으로 로그인해서 토큰을 받는다. 그 토큰으로 `/users/<본인 userId>`나 `/users/current`를 호출한다. | 클라이언트에 `authorization_code` grant와 절대 URI로 된 redirect URI가 필요하다(4.5). |
| B. trusted client의 client credentials 토큰을 쓴다 (테스트용으로 간단) | authority에 `ROLE_TRUSTED_CLIENT`가 있는 클라이언트로 client credentials 토큰을 받는다. 다른 사용자의 정보도 조회할 수 있다. | 서버끼리 연동하는 용도의 강한 권한이다. 운영 환경에서는 신중하게 쓴다. 샘플 데이터에 이런 클라이언트(예: `trusted_client`)가 들어 있는 경우가 있다. |
| C. 고객 관리자 직원 계정의 사용자 토큰을 쓴다 | `customermanagergroup`에 속한 직원(Employee) 계정을 만들고(4.7), 그 계정으로 authorization code flow(4.2)에서 로그인해 토큰을 받는다. `ROLE_CUSTOMERMANAGERGROUP` 권한으로 다른 고객의 정보를 조회할 수 있다고 본다.**[출처: Claude]** | password grant는 쓸 수 없으므로 브라우저 로그인이 필요하다. |

먼저 Backoffice(System → OAuth → OAuth Clients)에서 각 클라이언트의 **Authorities**와 **Authorized grant types**를 확인하고, 어느 방법을 쓸지 정한다.

#### 4.6.5 `{baseSiteId}` 확인 방법

OCC API의 URL에 들어가는 `{baseSiteId}`는 **base site의 ID(`uid`)**이다. 아래 두 가지 방법으로 확인한다.**[출처: Claude]**

**Backoffice**

- WCMS → Website(또는 Base Commerce → Base Site)를 열면 사이트 목록이 나온다.
- 각 사이트의 **ID(Identifier)** 값이 `{baseSiteId}`이다.
- 같은 화면에서 **Channel**(B2C, B2B 등)도 확인할 수 있다.
- 메뉴 이름이나 위치는 버전이나 설정에 따라 다를 수 있다.

**hAC (Console → FlexibleSearch)**

```sql
SELECT {bs.uid}, {bs.name}, {ch.code}
FROM {BaseSite AS bs LEFT JOIN SiteChannel AS ch ON {bs.channel} = {ch.pk}}
```

- `{bs.uid}`가 `{baseSiteId}`이고, `{ch.code}`가 채널(B2C, B2B 등)이다.
- 채널 없이 ID만 보려면 `SELECT {uid}, {name} FROM {BaseSite}`로 충분하다.

> 채널도 함께 확인하는 이유: B2C용 OCC API(`/users/{userId}` 등)는 B2C 채널의 사이트에서만 호출할 수 있도록 제한되어 있다고 알려져 있다.**[출처: Claude]** B2B 채널의 사이트로 호출하면 `It's not allowed to execute this call from the current channel`(`AccessDeniedError`)이 돌아왔다(실제 사례). B2B 채널의 사이트에서는 B2B용 API인 **`/orgUsers/{userId}`**로 바꿔서 호출하자 성공했다(실제 사례). 사이트의 채널에 맞는 API를 고른다.

| 사이트 채널 | 사용자 정보 조회 API |
|---|---|
| B2C | `GET /occ/v2/{baseSiteId}/users/{userId}` |
| B2B | `GET /occ/v2/{baseSiteId}/orgUsers/{userId}` (실제로 성공) |

### 4.7 고객 관리자 직원 계정을 ImpEx로 만들기 (실제 사례)

SAP Learning에 실린 ImpEx를 hAC(Console → ImpEx Import)에서 import했다. 자료 그대로는 UPDATE 문이 실패했고, **password encoding을 `pbkdf2`에서 `argon2`로 바꾸자 전부 성공했다.**

#### 4.7.1 성공한 ImpEx

```
$passwordEncoding=argon2
$defaultPassword=<비밀번호>
$setPassword=@encodedPassword[translator=de.hybris.platform.impex.jalo.translators.ConvertPlaintextToEncodedUserPasswordTranslator][default='$passwordEncoding:$defaultPassword']

INSERT_UPDATE Employee;UID[unique=true];name;groups(uid);sessionLanguage(isocode);sessionCurrency(isocode)
;customerreviewmanager;Customer Review Manager;customermanagergroup;en;EUR

UPDATE Employee;UID[unique=true];loginDisabled;$setPassword
;customerreviewmanager;false;
```

- SAP Learning 자료와 다른 곳은 첫 줄(`$passwordEncoding=pbkdf2` → `argon2`)뿐이다.
- INSERT_UPDATE는 직원 계정을 만들고 `customermanagergroup`에 넣는다.
- UPDATE는 로그인을 허용(`loginDisabled=false`)하고 비밀번호를 설정한다. 비밀번호 칸이 비어 있으므로 `[default=...]`의 값(`argon2:<비밀번호>`)이 쓰인다.

#### 4.7.2 `pbkdf2`로는 실패한 이유

- `encoding:평문` 형식의 값에서 앞부분은 **비밀번호를 해시할 encoder의 이름**이다. `ConvertPlaintextToEncodedUserPasswordTranslator`가 평문을 그 encoder로 해시해서 저장한다.
- 이 환경(2211 JDK 21)의 Backoffice에서 사용자의 Password encoding 선택지를 확인하니 **표준, argon2, scrypt, bcrypt 네 개뿐이었고 `pbkdf2`가 없었다.** 그래서 `pbkdf2`를 지정한 UPDATE가 실패했다.
- SAP Learning 자료는 `pbkdf2`를 쓸 수 있던 버전을 전제로 쓰인 것으로 보인다.**[출처: Claude]** 이전 버전의 자료를 볼 때는 password grant(3장)처럼 바뀐 부분이 있다는 점에 주의한다.

| encoder | 설명 **[출처: Claude]** |
|---|---|
| `argon2` | 메모리를 많이 쓰게 해서 공격을 어렵게 하는 최신 방식. 현재 가장 권장되는 방식 중 하나 |
| `scrypt` | 역시 메모리를 많이 쓰는 방식 |
| `bcrypt` | 오래전부터 널리 쓰인 방식 |
| `pbkdf2` | 비밀번호에 salt를 섞어 해시를 여러 번 반복하는 방식(RFC 8018). **이 환경에서는 쓸 수 없었다.** |

> 주의: SAP Commerce에서 encoding `*`는 해시하지 않고 **평문으로 저장**한다는 뜻으로 쓰여 왔다고 알려져 있다.**[출처: Claude]** Backoffice의 "표준"이 `*`를 가리키는지는 확인하지 못했다. 원인이 확실해질 때까지는 `argon2`처럼 encoder를 명시한다.

#### 4.7.3 hAC의 ImpEx 에러 읽는 법

실패한 줄은 아래 형식으로 표시된다.

```
<헤더 줄>,,,,de.hybris.platform.impex.jalo.ImpExException[HY--1];<실패한 데이터 줄>
```

- `ImpExException[HY--1]`은 구체적인 원인이 들어 있지 않은 일반 오류이다. 이번에도 메시지에 encoder 이야기는 나오지 않았다.
- 원인을 좁힐 때는 **컬럼을 하나씩 빼면서 다시 import한다.** 이번에는 UPDATE에서 비밀번호 컬럼을 빼자 성공해서, 비밀번호 컬럼이 원인임을 알 수 있었다.
- 자세한 예외는 서버 콘솔 로그에 남는 경우가 많다.**[출처: Claude]**
- modifier는 `[이름=값]` 형식이다. `[default='...']`처럼 `=`로 잇는다(`:`가 아니다). 오타(`deault` 등)에도 주의한다.

> 참고: 한국어 Windows에서는 백슬래시(`\`)가 글꼴에 따라 `₩`로 보인다. 같은 문자이다. ImpEx에서 `\`는 줄 끝에 붙여 다음 줄로 이어 쓸 때 쓰는 정상적인 문자이다. 입력이 잘 안 되면 한/영 키로 영문 모드로 바꾸거나, 메모장에서 쓴 것을 붙여 넣는다.**[출처: Claude]**

#### 4.7.4 이 계정으로 토큰 받기 (브라우저 + Advanced REST Client)

직원 계정은 사람이 로그인하는 계정이다. JDK 21에서는 password grant를 쓸 수 없으므로 authorization code flow(+PKCE, 4.2)로 토큰을 받는다.

> **실제로 성공한 순서이다.** 이 순서로 직원 계정의 토큰을 받고, 5단계의 API 호출까지 성공했다. 도중에 4단계에서 한 번 `invalid_grant`가 났다. 원인은 **code 값을 잘못 입력한 것**이었고, 1단계부터 다시 해서 새 code를 정확히 복사해 바로 교환하자 성공했다. 흐름은 SAP Help의 "Authorization Code Flow" 페이지(6.1)를 따랐고, 도구 조작 방법과 주의점 중 표시가 있는 부분은 Claude가 덧붙였다.**[출처: Claude]**

**0단계: OAuth 클라이언트 `occ_client`의 설정 확인**

확인하는 대상은 로그인하는 **사용자(직원 계정)가 아니라**, 토큰을 요청하는 애플리케이션인 **OAuth 클라이언트 `occ_client`**(`OAuthClientDetails` 항목)이다. 토큰 요청의 `client_id=occ_client`에 해당한다.**[출처: Claude]**

| 주체 | 이번 예 | 어디에 있나 |
|---|---|---|
| 사용자 (누가 로그인하나) | `customerreviewmanager` (직원 계정) | Backoffice의 사용자(Employee) 화면 |
| **OAuth 클라이언트** (어느 애플리케이션이 토큰을 요청하나) | **`occ_client`** | Backoffice의 **OAuth Clients** 화면 |

보는 방법은 두 가지이다.**[출처: Claude]**

- **Backoffice**: System → OAuth → OAuth Clients에서 `occ_client`를 연다. 메뉴 이름이나 위치는 버전이나 설정에 따라 다를 수 있다. 메뉴가 안 보이면 Backoffice의 검색에서 `OAuthClientDetails` 타입을 찾는다.
- **hAC(Console → FlexibleSearch)**: 메뉴를 못 찾을 때 쓴다. 속성 이름은 Claude의 기억으로 적었다. 오류가 나면 `SELECT * FROM {OAuthClientDetails}`로 전체 컬럼을 본다.

```sql
SELECT {clientId}, {authorizedGrantTypes}, {registeredRedirectUri}, {requireProofKey}, {authorities}
FROM {OAuthClientDetails}
WHERE {clientId} = 'occ_client'
```

`occ_client`에 아래 값이 들어 있어야 한다.

| 항목 | 필요한 값 |
|---|---|
| Authorized grant types | `authorization_code`가 있어야 한다. 없으면 추가한다. |
| Registered redirect URI | **절대 URI**가 하나 이상 있어야 한다(4.5.3). 이 값을 적어 둔다. |
| Require proof key (`requireProofKey`) | `true`(기본)면 PKCE가 필요하다. 아래 순서는 PKCE를 쓰는 전제이다. |

redirect URI가 실제로 존재하는 페이지일 필요는 없다. 브라우저 주소창에서 `code` 값만 읽으면 된다(예: `https://localhost:9002/`).**[출처: Claude]**

**redirect URI는 어디에 쓰나**

redirect URI는 **로그인이 끝난 뒤 브라우저를 돌려보낼 주소**이다. 서버는 로그인에 성공하면 이 주소 뒤에 `?code=...`를 붙여 브라우저를 보낸다. 그 `code`를 토큰으로 바꾸는 흐름이다.

등록된 값을 **한 글자도 바꾸지 말고** 두 군데에 넣는다. 끝의 `/` 유무도 맞춘다.

| 단계 | 넣는 곳 |
|---|---|
| 2단계 (브라우저) | authorize URL의 `redirect_uri=` 뒤 |
| 4단계 (Advanced REST Client) | Body의 `redirect_uri` |

- 2단계 URL에 넣을 때는 URL 인코딩을 하는 것이 안전하다(예: `https://localhost:9002/callback` → `https%3A%2F%2Flocalhost%3A9002%2Fcallback`).**[출처: Claude]**
- 4단계의 Body는 Advanced REST Client가 인코딩하므로 그대로 넣는다.**[출처: Claude]**

**`requireProofKey=true`이면 (PKCE 필수)**

PKCE는 **code를 요청한 사람과 토큰으로 바꾸는 사람이 같은지** 확인하는 장치이다.**[출처: Claude]**

1. 먼저 비밀 값(**verifier**)을 만들고, 그것을 해시한 **challenge**를 만든다(1단계).
2. 2단계에서는 **challenge**만 보낸다.
3. 4단계에서 원래의 **verifier**를 보낸다. 서버가 verifier를 해시해서 challenge와 맞는지 확인한다.
4. 그래서 code를 가로챈 사람이 있어도 verifier를 모르면 토큰을 받을 수 없다.

| 단계 | 넣는 값 |
|---|---|
| 2단계 authorize URL | `code_challenge=<challenge>&code_challenge_method=S256` |
| 4단계 Body | `code_verifier=<verifier>` |

- 2단계에는 **challenge**, 4단계에는 **verifier**를 넣는다. 반대로 넣으면 `invalid_grant`가 난다.**[출처: Claude]**
- 같은 쌍은 한 번만 쓴다. 다시 시험할 때는 1단계부터 새로 만든다.**[출처: Claude]**
- `requireProofKey=false`라면 1단계를 건너뛰고 `code_challenge`, `code_challenge_method`, `code_verifier`를 빼도 된다(4.5.2).

**1단계: code verifier와 code challenge 만들기 (PowerShell)**

아래 명령(4.2.2와 같다)을 실행하고, 출력된 `verifier`와 `challenge` 두 줄을 메모장에 복사해 둔다.

```powershell
$bytes = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes); $verifier = [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+','-').Replace('/','_'); $hash = [Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::ASCII.GetBytes($verifier)); $challenge = [Convert]::ToBase64String($hash).TrimEnd('=').Replace('+','-').Replace('/','_'); "verifier=$verifier"; "challenge=$challenge"
```

**2단계: 브라우저에서 로그인**

```
https://localhost:9002/authorizationserver/oauth/authorize?client_id=occ_client&response_type=code&redirect_uri=<등록된 redirect URI>&code_challenge=<challenge>&code_challenge_method=S256
```

- 로그인 페이지가 나오면 직원 계정(`customerreviewmanager`)과 ImpEx에서 설정한 비밀번호로 로그인한다.
- 동의(consent) 화면이 나오면 허용한다.

**3단계: code 값 가져오기**

로그인하면 브라우저가 `<redirect URI>?code=XXXXXXXX`로 이동한다.

- 페이지가 오류나 빈 화면이어도 상관없다. **주소창의 `code=` 뒤의 값**을 복사한다.
- code는 유효 기간이 짧고 한 번만 쓸 수 있다. 바로 4단계로 넘어간다.**[출처: Claude]**

**4단계: Advanced REST Client로 토큰 교환**

| 항목 | 값 |
|---|---|
| Method | `POST` |
| URL | `https://localhost:9002/authorizationserver/oauth/token` |
| Headers 탭 | `Content-Type: application/x-www-form-urlencoded` |
| Body 탭 | `application/x-www-form-urlencoded`을 선택하고 아래 값을 입력 |

| Body 이름 | 값 |
|---|---|
| `grant_type` | `authorization_code` |
| `code` | 3단계에서 복사한 값 |
| `redirect_uri` | 2단계에서 보낸 것과 같은 값 |
| `code_verifier` | 1단계의 **verifier** (challenge가 아님) |
| `client_id` | `occ_client` |
| `client_secret` | `occ_client`에 설정된 secret |

성공하면 `access_token`이 돌아온다. 클라이언트에 `refresh_token` grant가 있으면 refresh token도 함께 돌아올 수 있다.

**5단계: 받은 토큰으로 API 호출**

```
GET https://localhost:9002/occ/v2/{baseSiteId}/users/{userId}
Authorization: Bearer <4단계의 access_token>
```

- 위는 B2C 채널의 사이트일 때이다. **B2B 채널의 사이트라면 `/orgUsers/{userId}`**를 쓴다(4.6.5). 실제로는 B2B 사이트에서 `/orgUsers/{userId}`로 호출해서 사용자 정보가 돌아왔다.
- 사이트의 채널은 4.6.5의 방법으로 확인한다.

**막히기 쉬운 곳****[출처: Claude]**

| 증상 | 확인할 것 |
|---|---|
| 2단계에서 redirect URI 오류 | 등록된 값과 한 글자라도 다르면 실패한다. 끝의 `/` 유무도 확인한다. |
| 2단계에서 직원 계정으로 로그인이 안 된다 | 직원(Employee) 계정이 이 로그인 화면에서 허용되지 않는 설정일 가능성이 있다(확인하지 못함). 고객 계정으로 먼저 시험해서 흐름 자체가 동작하는지 본다. 고객 토큰으로는 본인 정보를 조회할 수 있다. |
| 4단계가 `invalid_grant`로 실패 | code가 만료되었거나 이미 사용되었다. `code_verifier`가 challenge와 짝이 맞지 않는다. `redirect_uri`가 2단계와 다르다. 1단계부터 다시 한다. |
| 4단계가 계속 실패 | SAP 문서에는 authorize 요청에서 받은 `JSESSIONID` 쿠키를 이후 요청에 포함해야 한다고 되어 있다(4.2.5). 브라우저 개발자 도구에서 `JSESSIONID` 값을 복사해서, 요청에 `Cookie: JSESSIONID=...` 헤더로 넣어 본다. |

## 5. 그래도 안 될 때 확인할 것

> 이 장의 확인 항목은 4장의 SAP 문서 내용(참조 번호가 붙은 항목)을 빼면 일반적인 SAP Commerce 운영 지식으로 적었다. **[출처: Claude]**

1. **OAuthClientDetails 데이터** (Backoffice: System → OAuth → OAuth Clients)
   - `occ_client`가 실제로 존재하는지 확인한다.
   - `authorizedGrantTypes`에 사용할 grant(`client_credentials`, `authorization_code`, SAML SSO라면 `saml_token`, 갱신을 쓴다면 `refresh_token`)가 들어 있는지 확인한다.
   - `clientSecret`이 맞는지 확인한다. 저장 방식(인코딩 여부)도 함께 본다.
   - authorization code flow라면 `registeredRedirectUri`가 요청의 `redirect_uri`와 맞는지 확인한다.
   - authorization code flow라면 `requireProofKey` 값을 확인한다. `true`(기본)면 `code_challenge`와 `code_verifier`가 필요하다.
   - authorization code flow라면 redirect URI가 절대 URI인지 확인한다(4.5.3).
   - `public` 값을 확인한다. public client(`true`)라면 secret 없이 `client_id`만 보내고, client credentials grant는 쓸 수 없다(4.5.1, 4.5.4).
   - 클라이언트를 import하거나 수정할 때 `InterceptorException`이 나면 4.5.4의 검증 조건을 확인한다.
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

오류가 계속되면 응답의 HTTP 상태 코드와 JSON의 `error`, `error_description`을 보고 원인을 좁힌다. 지원하지 않는 grant라면 `unsupported_grant_type`이 돌아온다(RFC 6749 5.2).

### 5.1 자주 하는 실수 (실제 사례)

| 증상 | 원인 | 해결 |
|---|---|---|
| 로그인 페이지 HTML이 돌아온다 | GET으로 보냈거나 파라미터를 query param에 넣었다. 토큰 엔드포인트의 필터에 걸리지 않고 로그인 페이지로 리다이렉트된다. | POST + `Content-Type: application/x-www-form-urlencoded` + 값은 body에 넣는다. |
| 403이 돌아온다 | URL을 `/oauth/token**s**`로 잘못 썼다(끝에 s). 존재하지 않는 경로라서 토큰 엔드포인트의 필터에 걸리지 않았다. 일반 보안 체인이 POST를 거부한 것으로 보인다(CSRF 검사로 추정 **[출처: Claude]**). | URL을 `/authorizationserver/oauth/token`으로 고친다. |
| URL을 고쳐도 토큰이 나오지 않는다 | `grant_type=password`로 보냈다. JDK 21에서는 password flow를 지원하지 않는다. | 애플리케이션 토큰이면 `client_credentials`(4.1), 사용자 토큰이면 authorization code flow(4.2)를 쓴다. |
| Swagger UI에서 OCC API를 호출하면 401 `Full authentication is required to access this resource` | 토큰을 붙이지 않았다. | Swagger UI의 **Authorize** 버튼에서 토큰을 설정한다(4.6.1). |
| 토큰을 붙여 `/users/{userId}`를 호출하면 403 `Access is denied` | client credentials 토큰에는 사용자 권한이 없다. | 사용자 토큰 또는 trusted client의 토큰을 쓴다(4.6.4). |
| 직원 계정을 만드는 ImpEx의 UPDATE 문이 `ImpExException[HY--1]`로 실패한다 | password encoding으로 `pbkdf2`를 지정했지만, 이 환경에는 `pbkdf2` encoder가 없다(표준, argon2, scrypt, bcrypt만 있다). | `$passwordEncoding=argon2`로 바꾼다(4.7). |
| 로그인 후 302 다음에 404가 된다 | 정상이다. redirect URI에 실제 페이지가 없어서 404가 날 뿐이다. | 주소창의 `code=` 뒤의 값을 복사해서 바로 토큰 교환을 한다(4.7.4). 주소창에 `code=`가 없으면 authorize URL부터 다시 연다. |
| 토큰 교환(code → 토큰)이 `invalid_grant`로 실패한다 | 실제 사례에서는 **code 값을 잘못 입력**했다. 그 밖에 code 만료·재사용, verifier와 challenge의 짝 불일치, `redirect_uri` 불일치도 원인이 될 수 있다.**[출처: Claude]** | 주소창의 `code=` 뒤에서 `&` 앞까지를 정확히 복사한다. 한 번 실패한 code는 다시 쓰지 말고, 1단계(PKCE 값 생성)부터 다시 해서 새 code를 받아 바로 교환한다(4.7.4). |
| 토큰을 붙여 `/users/{userId}`를 호출하면 `It's not allowed to execute this call from the current channel`(`AccessDeniedError`) | 사이트가 B2B 채널인데 B2C용 API를 호출했다. | B2B 사이트에서는 `/orgUsers/{userId}`를 쓴다(4.6.5). |

### 5.2 응답으로 원인 찾기 (client credentials의 경우)

오류 코드(`invalid_client`, `unauthorized_client`, `unsupported_grant_type`)와 상태 코드는 RFC 6749 5.2에 따른다. 각 오류를 어디서 확인할지는 **[출처: Claude]**

| 응답 | 의미 |
|---|---|
| 200 + `access_token` | 엔드포인트와 클라이언트 설정이 정상이다. |
| 401 `invalid_client` | `client_id`나 `client_secret`이 틀렸다. Backoffice에서 클라이언트의 secret을 확인한다. |
| 400 `unauthorized_client` 등 | 클라이언트의 `authorizedGrantTypes`에 `client_credentials`가 없다. |
| 400 `unsupported_grant_type` | 지원하지 않는 grant(`password` 등)를 보냈다. |
| 403 | URL이 틀렸을 가능성이 크다(5.1, 실제 사례). 응답 본문과 서버 콘솔 로그(Spring Security 메시지)를 확인한다. **[출처: Claude]** |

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
| [Client Configuration](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/aa417173fe4a4ba5a473c93eb730a417/314e4195d6a14498832f04456967ecf2.html?locale=en-US&version=v2211) | confidential / public client 구분(`public` 속성), `requireProofKey`(기본 `true`), redirect URI는 절대 URI만(`authserver.authorizationCode.absolute.redirect.uri.check`), `DefaultOAuthClientDetailsValidator`의 검증 조건과 dry run 모드(`authserver.client.validation.dry.run`). |

> 주의: Help Portal에서 "application token"으로 검색하면 SAP BTP(SaaS Provisioning service)나 Search Service(IAS)의 페이지가 먼저 나온다. 이 페이지들은 토큰을 발급하는 서버가 Commerce의 `/authorizationserver`가 아니므로 참고하지 않는다.

### 6.2 RFC 6749 (OAuth 2.0): "form 방식"의 근거

https://www.rfc-editor.org/rfc/rfc6749

> 아래 표의 각 절의 요약은 Claude가 정리했다. 이 문서를 만들 때 RFC 원문을 직접 열어 대조하지는 않았다. **[출처: Claude]**

"form 방식"은 SAP 고유 규칙이 아니라 OAuth 2.0 표준의 규칙이다. 여기서 "form"이란 HTML `<form>`이 POST할 때 쓰는 `application/x-www-form-urlencoded` 형식을 말한다. 즉 `key=value&key2=value2` 문자열을 URL 뒤가 아니라 **요청 body**에 넣는 방식이다.

| 절 | 내용 |
|---|---|
| 3.2 Token Endpoint | 토큰 요청은 반드시 HTTP POST로 보내야 한다. |
| 4.1.3 Access Token Request (authorization code) | `grant_type=authorization_code`, `code`, (보냈다면) `redirect_uri`를 form 형식으로 body에 넣는다. |
| 4.4.2 Access Token Request (client credentials) | `grant_type=client_credentials`를 `application/x-www-form-urlencoded` 형식으로 요청 body에 넣는다. |
| 4.4.3 Access Token Response (client credentials) | client credentials의 응답에는 refresh token을 넣지 않는 것이 권장된다(SHOULD NOT). |
| 5.2 Error Response | 토큰 요청 실패 시의 오류 코드. `invalid_client`(클라이언트 인증 실패, 401 가능), `unauthorized_client`(이 클라이언트에 허용되지 않은 grant), `unsupported_grant_type`(서버가 지원하지 않는 grant) 등. 기본 상태 코드는 400. |
| 6 Refreshing an Access Token | `grant_type=refresh_token`, `refresh_token`을 form 형식으로 body에 넣는다. 새 refresh token이 함께 발급될 수 있다. |
| 2.3.1 Client Password | `client_id` / `client_secret`은 HTTP Basic 인증이 기본이다. body에 넣는 것도 허용하지만 권장하지 않는다. |
| 부록 B | `application/x-www-form-urlencoded`의 인코딩 규칙 |

### 6.3 Spring Authorization Server

> 이 절은 Claude의 지식으로 적었다. 이 문서를 만들 때 Spring 문서를 직접 열어 대조하지는 않았다. **[출처: Claude]**

- 토큰 엔드포인트 필터(`OAuth2TokenEndpointFilter`)는 기본적으로 **POST 요청만** 처리한다.
- GET 요청은 이 필터에 걸리지 않고 다음 보안 체인으로 넘어가서 로그인 페이지로 리다이렉트된다(1장의 현상).
- 문서: https://docs.spring.io/spring-authorization-server/reference/protocol-endpoints.html (OAuth2 Token Endpoint 항목)

### 6.4 OCC API 호출(4.6)의 근거

#### 6.4.1 `UsersController`의 필요 권한 (SAP Commerce Javadoc)

[UsersController (hybris Commerce Suite 1905) Javadoc](https://help.sap.com/doc/02d5152884b34821a06408495ba0b771/1905/en-US/de/hybris/platform/ycommercewebservices/v2/controller/UsersController.html)

`getUser`(`GET /{userId}`)에 아래 annotation이 붙어 있다.

```java
@Secured({"ROLE_CUSTOMERGROUP","ROLE_TRUSTED_CLIENT","ROLE_CUSTOMERMANAGERGROUP"})
@RequestMapping(value="/{userId}", method=GET)
public UserWsDTO getUser(...)
```

- 같은 클래스의 `replaceUser`, `getUserCustomerGroups` 등에도 같은 세 권한이 지정되어 있다.
- 이 권한 중 어느 것도 없는 토큰(일반 클라이언트의 client credentials 토큰 등)으로 호출하면 403이 된다(4.6.3).

> 주의: 공개된 Javadoc은 **1905** 버전(`ycommercewebservices`)이다. 2211 버전의 Javadoc은 SAP 계정 로그인이 필요해서 확인하지 못했다. 2211에서는 controller가 `commercewebservices` extension에 있다 **[출처: Claude]**. 실제 프로젝트의 `UsersController` 소스에서 `@Secured`를 확인할 것.

#### 6.4.2 RFC 6750 (Bearer Token Usage): Bearer 헤더와 401 / 403

https://www.rfc-editor.org/rfc/rfc6750

> 아래 요약은 Claude가 정리했다. RFC 원문을 직접 열어 대조하지는 않았다. **[출처: Claude]**

| 절 | 내용 |
|---|---|
| 2.1 Authorization Request Header Field | 토큰은 `Authorization: Bearer <access_token>` 형식의 헤더로 보낸다(4.6.1). |
| 3.1 Error Codes | `invalid_token`(토큰이 없거나 잘못되었거나 만료됨)은 **401**, `insufficient_scope`(토큰의 권한이 부족함)는 **403**으로 응답한다. |

#### 6.4.3 RFC 9110 (HTTP Semantics): 401과 403의 의미

https://www.rfc-editor.org/rfc/rfc9110

> 아래 요약은 Claude가 정리했다. RFC 원문을 직접 열어 대조하지는 않았다. **[출처: Claude]**

| 절 | 내용 |
|---|---|
| 15.5.2 401 Unauthorized | 유효한 인증 정보가 없어서 요청이 처리되지 않았다. |
| 15.5.4 403 Forbidden | 서버는 요청을 이해했지만 처리를 거부했다. 인증 정보가 있어도 권한이 부족하면 이 코드가 된다. |

> `Full authentication is required to access this resource`는 인증 정보 없이 보호된 리소스에 접근했을 때 Spring Security가 돌려주는 메시지이다. `Access is denied`는 인증은 되었지만 `@Secured` 등의 권한 검사에 실패했을 때의 메시지이다. **[출처: Claude]**
