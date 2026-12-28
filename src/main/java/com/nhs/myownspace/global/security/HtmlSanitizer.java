package com.nhs.myownspace.global.security;

import com.nhs.myownspace.global.storage.media.SampleImages;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Component;

/**
 * 글 본문 HTML 정화 (저장형 XSS 방지).
 * Toast UI 에디터가 만드는 서식 태그만 허용하고, 스크립트가 될 수 있는 것
 * (script, on* 이벤트 속성, javascript:/data: 주소, iframe, style 등)은 모두 제거한다.
 */
@Component
public class HtmlSanitizer {

    private static final Safelist SAFELIST = new EditorSafelist()
            .addTags("del", "s", "hr")
            // 체크리스트, 코드 블록 언어 표시 등 Toast UI 가 쓰는 속성
            .addAttributes("li", "class", "data-task", "data-task-checked")
            .addAttributes("code", "class", "data-language")
            .addAttributes("pre", "class")
            .addAttributes("th", "align")
            .addAttributes("td", "align")
            .removeProtocols("a", "href", "ftp")
            .addEnforcedAttribute("a", "rel", "noopener noreferrer nofollow");

    /** 상대 주소는 모두 지우되, 사이트에 있는 예시 그림(/samples/이름.svg)만 허용한다 */
    private static final class EditorSafelist extends Safelist {
        EditorSafelist() {
            super(Safelist.relaxed());
        }

        @Override
        public boolean isSafeAttribute(String tagName, Element el, Attribute attr) {
            return (tagName.equals("img") && attr.getKey().equals("src") && SampleImages.isSample(attr.getValue()))
                    || super.isSafeAttribute(tagName, el, attr);
        }
    }

    private static final Document.OutputSettings OUTPUT = new Document.OutputSettings().prettyPrint(false);

    public String sanitize(String html) {
        if (html == null || html.isEmpty()) return html;
        return Jsoup.clean(html, "", SAFELIST, OUTPUT);
    }
}
