package com.nhs.myownspace.global.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 글 본문(Toast UI HTML) 정화 규칙.
 * 스크립트가 될 수 있는 것은 모두 지우고, 에디터가 만드는 서식은 유지한다.
 */
class HtmlSanitizerTest {

    private final HtmlSanitizer sanitizer = new HtmlSanitizer();

    @Test
    void 이벤트_핸들러_속성과_script_태그를_제거한다() {
        String out = sanitizer.sanitize("<p onclick=\"x()\">a</p><img src=\"https://ok.example/a.png\" onerror=\"alert(1)\"><script>alert(3)</script>");

        assertThat(out).doesNotContain("onclick", "onerror", "script", "alert");
        assertThat(out).contains("<img src=\"https://ok.example/a.png\">");
    }

    @Test
    void 사이트에_있는_예시_그림만_상대_주소를_허용한다() {
        assertThat(sanitizer.sanitize("<img src=\"/samples/sea.svg\">")).contains("src=\"/samples/sea.svg\"");

        for (String src : new String[]{"/api/auth/logout", "/samples/../api/x.svg", "//evil.example/samples/a.svg", "/samples/a.svg?x=1"}) {
            assertThat(sanitizer.sanitize("<img src=\"" + src + "\">")).as(src).doesNotContain("src");
        }
        assertThat(sanitizer.sanitize("<a href=\"/samples/sea.svg\">a</a>")).doesNotContain("href");
    }

    @Test
    void javascript_링크와_data_이미지를_제거한다() {
        String out = sanitizer.sanitize("<a href=\"javascript:alert(2)\">link</a><img src=\"data:image/svg+xml;base64,PHN2Zz4=\">");

        assertThat(out).doesNotContain("javascript", "data:");
        assertThat(out).contains("link");
    }

    @Test
    void iframe_style_form_같은_위험_태그를_제거한다() {
        String out = sanitizer.sanitize("<iframe src=\"https://evil\"></iframe><style>*{}</style><form><input></form><p style=\"background:url(x)\">t</p>");

        assertThat(out).doesNotContain("iframe", "<style", "form", "input", "style=");
        assertThat(out).contains("<p>t</p>");
    }

    @Test
    void 외부_링크에는_rel_noopener를_붙인다() {
        String out = sanitizer.sanitize("<a href=\"https://example.com\">e</a>");

        assertThat(out).contains("href=\"https://example.com\"").contains("noopener");
    }

    @Test
    void 에디터가_만드는_서식은_유지한다() {
        String html = """
                <h2>제목</h2><p><strong>굵게</strong> <em>기울임</em> <del>취소</del><br></p>
                <blockquote><p>인용</p></blockquote>
                <ul><li class="task-list-item checked" data-task="true" data-task-checked="true"><p>할 일</p></li></ul>
                <ol start="3"><li><p>번호</p></li></ol>
                <pre><code data-language="java" class="lang-java">int a = 1;</code></pre>
                <table><thead><tr><th align="center">h</th></tr></thead><tbody><tr><td>d</td></tr></tbody></table><hr>
                """;

        String out = sanitizer.sanitize(html);

        assertThat(out).contains("<h2>", "<strong>", "<em>", "<del>", "<blockquote>", "<table>", "<th align=\"center\">", "<hr>");
        assertThat(out).contains("class=\"task-list-item checked\"", "data-task-checked=\"true\"");
        assertThat(out).contains("<ol start=\"3\">", "class=\"lang-java\"", "data-language=\"java\"");
    }

    @Test
    void null과_빈_문자열은_그대로() {
        assertThat(sanitizer.sanitize(null)).isNull();
        assertThat(sanitizer.sanitize("")).isEmpty();
    }
}
