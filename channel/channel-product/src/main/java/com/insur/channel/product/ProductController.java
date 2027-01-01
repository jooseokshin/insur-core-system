package com.insur.channel.product;

import com.insur.channel.coreclient.CoreApi;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 상품 안내와 견적 (로그인 없이 쓴다).
 */
@RestController
public class ProductController {

    private final ProductCatalog catalog;
    private final QuoteService quotes;

    public ProductController(ProductCatalog catalog, QuoteService quotes) {
        this.catalog = catalog;
        this.quotes = quotes;
    }

    public record ProductView(CoreApi.Product product, String className, List<RatingGuide.Field> ratingFields,
                              boolean creditInfoConsentRequired) {
        static ProductView of(CoreApi.Product p) {
            return new ProductView(p, RatingGuide.className(p.insrClsCd()), RatingGuide.fields(p.insrClsCd()),
                    RatingGuide.MEDICAL.equals(p.insrClsCd()));
        }
    }

    @GetMapping("/api/products")
    public List<ProductView> products() {
        return catalog.onSale().stream().map(ProductView::of).toList();
    }

    @GetMapping("/api/products/{prdCd}")
    public ProductView product(@PathVariable String prdCd) {
        return ProductView.of(catalog.require(prdCd));
    }

    @PostMapping("/api/quote")
    public QuoteService.QuoteResult quote(@RequestBody QuoteService.QuoteInput in) {
        return quotes.quote(in);
    }
}
