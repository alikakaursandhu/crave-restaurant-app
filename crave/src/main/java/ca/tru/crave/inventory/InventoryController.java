package ca.tru.crave.inventory;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.user.CurrentUser;
import ca.tru.crave.user.User;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InventoryController {

    private final IngredientRepository ingredients;
    private final InventoryTxnRepository txns;
    private final InventoryService inventory;
    private final AuditService audit;
    private final CurrentUser currentUser;

    public InventoryController(IngredientRepository ingredients, InventoryTxnRepository txns,
                               InventoryService inventory, AuditService audit, CurrentUser currentUser) {
        this.ingredients = ingredients;
        this.txns = txns;
        this.inventory = inventory;
        this.audit = audit;
        this.currentUser = currentUser;
    }

    public record IngredientDto(Long id, String name, String unit, BigDecimal onHand, BigDecimal reserved,
                                BigDecimal available, BigDecimal lowStockThreshold, BigDecimal reorderQuantity,
                                boolean low, boolean active) {
        static IngredientDto from(Ingredient i) {
            return new IngredientDto(i.getId(), i.getName(), i.getUnit(), i.getOnHand(), i.getReserved(),
                    i.available(), i.getLowStockThreshold(), i.getReorderQuantity(), i.isLow(), i.isActive());
        }
    }

    public record TxnDto(Long id, String ingredient, String unit, String type, BigDecimal quantity, Long orderId,
                         String reason, String actorName, Instant createdAt) {
    }

    public record IngredientUpsert(String name, String unit, BigDecimal lowStockThreshold, BigDecimal reorderQuantity,
                                   Boolean active, BigDecimal openingStock) {
    }

    public record Receipt(BigDecimal quantity, String note) {
    }

    /** Read-only stock list for staff (kitchen uses it to request waste adjustments). */
    @GetMapping("/api/staff/ingredients")
    @Transactional(readOnly = true)
    public List<IngredientDto> staffList() {
        return ingredients.findAllByOrderByNameAsc().stream().filter(Ingredient::isActive).map(IngredientDto::from).toList();
    }

    @GetMapping("/api/manager/inventory")
    @Transactional(readOnly = true)
    public List<IngredientDto> list() {
        return ingredients.findAllByOrderByNameAsc().stream().map(IngredientDto::from).toList();
    }

    @GetMapping("/api/manager/inventory/ledger")
    @Transactional(readOnly = true)
    public List<TxnDto> ledger(@RequestParam(required = false) Long ingredientId) {
        var page = PageRequest.of(0, 100);
        var list = ingredientId == null ? txns.findByOrderByCreatedAtDesc(page)
                : txns.findByIngredientIdOrderByCreatedAtDesc(ingredientId, page);
        return list.stream().map(t -> new TxnDto(t.getId(), t.getIngredient().getName(), t.getIngredient().getUnit(),
                t.getType().name(), t.getQuantity(), t.getOrderId(), t.getReason(), t.getActorName(), t.getCreatedAt()))
                .toList();
    }

    @PostMapping("/api/manager/inventory")
    @Transactional
    public IngredientDto create(@RequestBody IngredientUpsert req) {
        User manager = currentUser.get();
        Ingredient i = new Ingredient();
        apply(i, req);
        if (ingredients.findAllByOrderByNameAsc().stream().anyMatch(x -> x.getName().equalsIgnoreCase(i.getName()))) {
            throw ApiException.field("name", "An ingredient with this name already exists.");
        }
        ingredients.save(i);
        audit.record(manager, "INGREDIENT_CREATED", i.getName());
        if (req.openingStock() != null && req.openingStock().signum() > 0) {
            inventory.receive(i.getId(), req.openingStock(), "Opening stock", manager);
        }
        return IngredientDto.from(i);
    }

    @PutMapping("/api/manager/inventory/{id}")
    @Transactional
    public IngredientDto update(@PathVariable Long id, @RequestBody IngredientUpsert req) {
        Ingredient i = ingredients.findById(id).orElseThrow(() -> ApiException.notFound("Ingredient not found."));
        apply(i, req);
        audit.record(currentUser.get(), "INGREDIENT_UPDATED", i.getName());
        return IngredientDto.from(i);
    }

    @PostMapping("/api/manager/inventory/{id}/receive")
    public IngredientDto receive(@PathVariable Long id, @RequestBody Receipt req) {
        return IngredientDto.from(inventory.receive(id, req.quantity(), req.note(), currentUser.get()));
    }

    /** Managers apply adjustments directly (they are the approvers). */
    @PostMapping("/api/manager/inventory/{id}/adjust")
    public IngredientDto adjust(@PathVariable Long id, @RequestBody Receipt req) {
        return IngredientDto.from(inventory.adjust(id, req.quantity(), req.note(), currentUser.get(), null));
    }

    private static void apply(Ingredient i, IngredientUpsert req) {
        if (req.name() == null || req.name().isBlank() || req.name().length() > 80) {
            throw ApiException.field("name", "Ingredient name is required (max 80 characters).");
        }
        if (req.unit() == null || req.unit().isBlank() || req.unit().length() > 10) {
            throw ApiException.field("unit", "Unit is required (e.g. kg, L, pcs).");
        }
        if (req.lowStockThreshold() == null || req.lowStockThreshold().signum() < 0) {
            throw ApiException.field("lowStockThreshold", "Low-stock level must be zero or more.");
        }
        i.setName(req.name().trim());
        i.setUnit(req.unit().trim());
        i.setLowStockThreshold(req.lowStockThreshold());
        i.setReorderQuantity(req.reorderQuantity() == null ? BigDecimal.ZERO : req.reorderQuantity().max(BigDecimal.ZERO));
        if (req.active() != null) {
            i.setActive(req.active());
        }
    }
}
