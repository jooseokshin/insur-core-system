package com.insur.channel.app;

import com.insur.channel.common.ChannelException;
import com.insur.channel.mcp.mobile.MobileApi;
import com.insur.channel.product.ProductController;
import com.insur.channel.product.QuoteService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 시험용 모바일 서버: 모바일 서버와 같은 상품·견적 컨트롤러(channel-product)를 이 프로세스에서 부르고,
 * 결과를 JSON 으로 바꿔 MCP 의 레코드로 읽는다. 그래서 모바일 서버 응답 모양과 MCP 레코드가 어긋나면 이 시험이 깨진다.
 * HTTP 연계 자체(오류 코드 전달, 연결 실패)는 channel-mcp 의 HttpMobileApiTest 가 본다.
 */
class InProcessMobileApi implements MobileApi {

    private final ProductController controller;
    private final JsonMapper json;
    final List<QuoteInput> quotes = new ArrayList<>();
    volatile boolean down;

    InProcessMobileApi(ProductController controller, JsonMapper json) {
        this.controller = controller;
        this.json = json;
    }

    void reset() {
        quotes.clear();
        down = false;
    }

    @Override
    public List<ProductView> products() {
        check();
        return json.convertValue(controller.products(), new TypeReference<List<ProductView>>() {
        });
    }

    @Override
    public ProductView product(String prdCd) {
        check();
        return json.convertValue(controller.product(prdCd), ProductView.class);
    }

    @Override
    public synchronized QuoteResult quote(QuoteInput input) {
        check();
        quotes.add(input);
        QuoteService.QuoteInput in = json.convertValue(input, QuoteService.QuoteInput.class);
        return json.convertValue(controller.quote(in), QuoteResult.class);
    }

    private void check() {
        if (down) {
            throw new ChannelException(HttpStatus.SERVICE_UNAVAILABLE, "E-MCP-004", "시험: 모바일 서버 중단");
        }
    }
}
