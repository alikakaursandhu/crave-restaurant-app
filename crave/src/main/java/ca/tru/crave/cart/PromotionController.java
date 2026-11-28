package ca.tru.crave.cart;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.user.CurrentUser;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Manager management of promotion codes used in the cart (Customer FR 5). */
@RestController
public class PromotionController {

    private final PromotionRepository promotions;
    private final CurrentUser currentUser;
    private final AuditService audit;

    public PromotionController(PromotionRepository promotions, CurrentUser currentUser, AuditService audit) {
        this.promotions = promotions;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    public record PromotionRequest(String code, String description, Promotion.Type type, BigDecimal discountValue,
                                   BigDecimal minSubtotal, LocalDate validFrom, LocalDate validTo) {
    }

    @GetMapping("/api/manager/promotions")
    public List<Promotion> list() {
        return promotions.findAllByOrderByValidToDesc();
    }

    @PostMapping("/api/manager/promotions")
    @Transactional
    public Promotion create(@RequestBody PromotionRequest req) {
        if (req.code() == null || !req.code().trim().matches("[A-Za-z0-9]{3,30}")) {
            throw ApiException.field("code", "Use 3-30 letters or numbers for the code.");
        }
        String code = req.code().trim().toUpperCase();
        if (promotions.findByCodeIgnoreCase(code).isPresent()) {
            throw ApiException.field("code", "That code already exists.");
        }
        if (req.description() == null || req.description().isBlank() || req.description().length() > 120) {
            throw ApiException.field("description", "Enter a short description (max 120 characters).");
        }
        if (req.type() == null) {
            throw ApiException.field("type", "Choose a discount type.");
        }
        if (req.discountValue() == null || req.discountValue().signum() <= 0
                || (req.type() == Promotion.Type.PERCENT && req.discountValue().compareTo(BigDecimal.valueOf(100)) > 0)) {
            throw ApiException.field("discountValue", "Enter a positive value (percent cannot exceed 100).");
        }
        if (req.validFrom() == null || req.validTo() == null || req.validTo().isBefore(req.validFrom())) {
            throw ApiException.field("validTo", "The end date must be on or after the start date.");
        }
        Promotion p = new Promotion();
        p.setCode(code);
        p.setDescription(req.description().trim());
        p.setType(req.type());
        p.setDiscountValue(req.discountValue());
        p.setMinSubtotal(req.minSubtotal() == null ? BigDecimal.ZERO : req.minSubtotal().max(BigDecimal.ZERO));
        p.setValidFrom(req.validFrom());
        p.setValidTo(req.validTo());
        promotions.save(p);
        audit.record(currentUser.get(), "PROMOTION_CREATED", code);
        return p;
    }

    @PostMapping("/api/manager/promotions/{id}/active")
    @Transactional
    public Promotion setActive(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        Promotion p = promotions.findById(id).orElseThrow(() -> ApiException.notFound("Promotion not found."));
        p.setActive(Boolean.TRUE.equals(body.get("active")));
        audit.record(currentUser.get(), p.isActive() ? "PROMOTION_ENABLED" : "PROMOTION_DISABLED", p.getCode());
        return p;
    }
}
