## 목표

sap commerce cloud accelerator 2211 jdk21 에서 운영되고있는 현행 웹프로그램을 composable storefront로 이행하기로 합니다.

## 이행대상 extension의 선정

`bin/custom/` 하위의 extension 중에서, 아래 (1), (2) 중 하나라도 해당사항이 있는 것

- (1) accelerator ui 혹은 비추천 occ를 이유로 deprecated된 extension과 의존관계에 있는 것
- (2) storefront extension과 의존관계에 있는 것

## 비공유 표시 `/** ... **/`

`/**`와 `**/`로 감싼 내용은 공유하지 않는 정보입니다. 한국어 파일에만 적고, 일본어 번역본(`_ja.md`)에는 넣지 않습니다.

한 줄인 경우:

```markdown
/** 공유하지 않는 내용 **/
```

여러 줄인 경우:

```markdown
/**
- 공유하지 않는 내용 1
- 공유하지 않는 내용 2
**/
```

- `/**` 뒤와 `**/` 앞에는 공백이나 줄바꿈을 넣습니다. 붙여 쓰면 미리보기에서 `**`가 사라지고 굵은 글씨로 보입니다.
- 여러 줄은 줄마다 표시하지 않고 한 번에 감쌉니다.
- `/my-company/**` 같은 경로와 코드 블록 안의 주석은 비공유 표시로 보지 않습니다.
