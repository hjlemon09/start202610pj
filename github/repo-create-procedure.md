# GitHub 리포지토리 생성 절차

## 처음 한 번만
| # | 작업 | 담당 |
|---|---|---|
| 1 | `gh` 설치 (`winget install --id GitHub.cli`) | Claude |
| 2 | `gh auth login`으로 로그인 (브라우저 인증) | **본인** |

## 리포지토리 만들 때마다
| # | 작업 | 담당 |
|---|---|---|
| 1 | 이름, public/private, 새로 만들지 기존 폴더를 올릴지 알려주기 | **본인** |
| 2 | 로컬 폴더 준비 (`git init`, `.gitignore`, README) | Claude |
| 3 | 올리면 안 되는 파일(비밀번호, 키, 사내 자료) 확인 | **본인** (Claude가 목록을 보여줌) |
| 4 | 첫 커밋 | Claude |
| 5 | `gh repo create`로 GitHub에 만들고 push | Claude (실행 전에 확인을 받음) |
| 6 | GitHub에서 결과 확인 | **본인** |

## 참고
- 로그인, 토큰, 비밀번호 입력은 항상 본인이 해야 함
- public으로 올리면 누구나 볼 수 있으니, 3번 확인을 꼭 할 것
