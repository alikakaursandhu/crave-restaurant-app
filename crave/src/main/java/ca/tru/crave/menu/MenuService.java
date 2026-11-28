package ca.tru.crave.menu;

import ca.tru.crave.audit.AuditService;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.common.PageDto;
import ca.tru.crave.inventory.Ingredient;
import ca.tru.crave.inventory.IngredientRepository;
import ca.tru.crave.menu.MenuDtos.CategoryDto;
import ca.tru.crave.menu.MenuDtos.CategoryUpsert;
import ca.tru.crave.menu.MenuDtos.GroupDto;
import ca.tru.crave.menu.MenuDtos.GroupUpsert;
import ca.tru.crave.menu.MenuDtos.MenuItemDto;
import ca.tru.crave.menu.MenuDtos.MenuItemUpsert;
import ca.tru.crave.menu.MenuDtos.OptionDto;
import ca.tru.crave.menu.MenuDtos.OptionUpsert;
import ca.tru.crave.menu.MenuDtos.RecipeDto;
import ca.tru.crave.menu.MenuDtos.RecipeUpsert;
import ca.tru.crave.order.OrderItemRepository;
import ca.tru.crave.user.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Menu browsing (Customer FR 3) and menu management (Manager FR 5). */
@Service
public class MenuService {

    private final MenuItemRepository items;
    private final CategoryRepository categories;
    private final IngredientRepository ingredients;
    private final OrderItemRepository orderItems;
    private final AuditService audit;
    private final Clock clock;

    public MenuService(MenuItemRepository items, CategoryRepository categories, IngredientRepository ingredients,
                       OrderItemRepository orderItems, AuditService audit, Clock clock) {
        this.items = items;
        this.categories = categories;
        this.ingredients = ingredients;
        this.orderItems = orderItems;
        this.audit = audit;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- availability

    /**
     * Returns null when {@code quantity} units can be made right now, otherwise a customer-facing reason.
     * Stock-based availability means items automatically show as "Sold out" when an ingredient runs out.
     */
    public String unavailableReason(MenuItem item, int quantity, Collection<ModifierOption> options) {
        if (item.getStatus() == MenuItemStatus.ARCHIVED) {
            return "No longer on the menu";
        }
        if (item.getStatus() == MenuItemStatus.DISABLED) {
            return "Currently unavailable";
        }
        Map<Long, BigDecimal> needs = ingredientNeeds(item, quantity, options);
        Map<Long, Ingredient> byId = new HashMap<>();
        ingredients.findAllById(needs.keySet()).forEach(i -> byId.put(i.getId(), i));
        for (Map.Entry<Long, BigDecimal> need : needs.entrySet()) {
            Ingredient ing = byId.get(need.getKey());
            if (ing == null || !ing.isActive() || ing.available().compareTo(need.getValue()) < 0) {
                return quantity > 1 ? "Only limited quantity left" : "Sold out";
            }
        }
        return null;
    }

    public static Map<Long, BigDecimal> ingredientNeeds(MenuItem item, int quantity, Collection<ModifierOption> options) {
        Map<Long, BigDecimal> needs = new HashMap<>();
        BigDecimal q = BigDecimal.valueOf(quantity);
        for (RecipeLine line : item.getRecipe()) {
            needs.merge(line.getIngredient().getId(), line.getQuantity().multiply(q), BigDecimal::add);
        }
        for (ModifierOption opt : options) {
            if (opt.getIngredient() != null && opt.getIngredientQuantity() != null
                    && opt.getIngredientQuantity().signum() > 0) {
                needs.merge(opt.getIngredient().getId(), opt.getIngredientQuantity().multiply(q), BigDecimal::add);
            }
        }
        return needs;
    }

    // ---------------------------------------------------------------- reading

    @Transactional(readOnly = true)
    public PageDto<MenuItemDto> browse(String q, Long categoryId, int page, int size) {
        String like = (q == null || q.isBlank()) ? null : "%" + q.trim().toLowerCase() + "%";
        var result = items.search(EnumSet.of(MenuItemStatus.ACTIVE, MenuItemStatus.DISABLED), categoryId, like,
                PageRequest.of(Math.max(page, 0), PageDto.clampSize(size, 12)));
        return PageDto.of(result, m -> toDto(m, false));
    }

    @Transactional(readOnly = true)
    public PageDto<MenuItemDto> adminList(String q, Long categoryId, boolean includeArchived, int page, int size) {
        String like = (q == null || q.isBlank()) ? null : "%" + q.trim().toLowerCase() + "%";
        Set<MenuItemStatus> statuses = includeArchived ? EnumSet.allOf(MenuItemStatus.class)
                : EnumSet.of(MenuItemStatus.ACTIVE, MenuItemStatus.DISABLED);
        var result = items.search(statuses, categoryId, like, PageRequest.of(Math.max(page, 0), PageDto.clampSize(size, 20)));
        return PageDto.of(result, m -> toDto(m, true));
    }

    @Transactional(readOnly = true)
    public MenuItemDto get(Long id, boolean admin) {
        MenuItem item = items.findById(id)
                .filter(m -> admin || m.getStatus() != MenuItemStatus.ARCHIVED)
                .orElseThrow(() -> ApiException.notFound("This menu item could not be found."));
        return toDto(item, admin);
    }

    @Transactional(readOnly = true)
    public List<MenuItemDto> popular(int limit) {
        var since = clock.instant().minus(Duration.ofDays(30));
        List<Long> ids = orderItems.topSellingMenuItemIds(since, PageRequest.of(0, limit * 2));
        List<MenuItemDto> result = new ArrayList<>();
        for (Long id : ids) {
            items.findById(id).filter(m -> m.getStatus() == MenuItemStatus.ACTIVE)
                    .ifPresent(m -> result.add(toDto(m, false)));
            if (result.size() >= limit) {
                break;
            }
        }
        if (result.isEmpty()) {
            items.findByStatusOrderByNameAsc(MenuItemStatus.ACTIVE).stream().limit(limit)
                    .forEach(m -> result.add(toDto(m, false)));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<CategoryDto> categories() {
        return categories.findAllByOrderBySortOrderAscNameAsc().stream()
                .map(c -> new CategoryDto(c.getId(), c.getName(), c.getSortOrder(), items.countByCategoryId(c.getId())))
                .toList();
    }

    public MenuItemDto toDto(MenuItem m, boolean admin) {
        String reason = unavailableReason(m, 1, List.of());
        List<GroupDto> groups = m.getModifierGroups().stream()
                .map(g -> new GroupDto(g.getId(), g.getName(), g.isRequired(), g.getMaxSelect(),
                        g.getOptions().stream().map(o -> new OptionDto(o.getId(), o.getName(), o.getPriceDelta(),
                                admin && o.getIngredient() != null ? o.getIngredient().getId() : null,
                                admin ? o.getIngredientQuantity() : null)).toList()))
                .toList();
        List<RecipeDto> recipe = admin ? m.getRecipe().stream()
                .map(r -> new RecipeDto(r.getIngredient().getId(), r.getIngredient().getName(),
                        r.getIngredient().getUnit(), r.getQuantity())).toList() : List.of();
        return new MenuItemDto(m.getId(), m.getCategory().getId(), m.getCategory().getName(), m.getName(),
                m.getDescription(), m.getPrice(), m.getEmoji(), m.getAllergens(), m.getTags(), m.getStatus(),
                reason == null, reason, m.getSortOrder(), groups, recipe);
    }

    // ---------------------------------------------------------------- management

    @Transactional
    public MenuItemDto create(MenuItemUpsert req, User manager) {
        MenuItem item = new MenuItem();
        apply(item, req, manager);
        items.save(item);
        audit.record(manager, "MENU_ITEM_CREATED", item.getName() + " $" + item.getPrice());
        return toDto(item, true);
    }

    @Transactional
    public MenuItemDto update(Long id, MenuItemUpsert req, User manager) {
        MenuItem item = items.findById(id).orElseThrow(() -> ApiException.notFound("Menu item not found."));
        BigDecimal oldPrice = item.getPrice();
        apply(item, req, manager);
        audit.record(manager, "MENU_ITEM_UPDATED", item.getName()
                + (oldPrice.compareTo(item.getPrice()) != 0 ? " price $" + oldPrice + " -> $" + item.getPrice() : ""));
        return toDto(item, true);
    }

    @Transactional
    public MenuItemDto setStatus(Long id, MenuItemStatus status, User manager) {
        MenuItem item = items.findById(id).orElseThrow(() -> ApiException.notFound("Menu item not found."));
        item.setStatus(status);
        item.setUpdatedAt(clock.instant());
        item.setUpdatedBy(manager.getFullName());
        audit.record(manager, "MENU_ITEM_" + status.name(), item.getName());
        return toDto(item, true);
    }

    private void apply(MenuItem item, MenuItemUpsert req, User manager) {
        Category category = categories.findById(req.categoryId())
                .orElseThrow(() -> ApiException.field("categoryId", "Choose a valid category."));
        item.setCategory(category);
        item.setName(req.name().trim());
        item.setDescription(req.description().trim());
        item.setPrice(req.price().setScale(2, java.math.RoundingMode.HALF_UP));
        item.setEmoji(req.emoji() == null || req.emoji().isBlank() ? "🍽️" : req.emoji().trim());
        item.setAllergens(blankToNull(req.allergens()));
        item.setTags(blankToNull(req.tags()));
        item.setSortOrder(req.sortOrder());
        item.setUpdatedAt(clock.instant());
        item.setUpdatedBy(manager.getFullName());
        syncGroups(item, req.modifierGroups() == null ? List.of() : req.modifierGroups());
        syncRecipe(item, req.recipe() == null ? List.of() : req.recipe());
    }

    /** Updates groups/options in place (keeps ids stable so customers' carts stay valid). */
    private void syncGroups(MenuItem item, List<GroupUpsert> wanted) {
        Map<Long, ModifierGroup> existing = new HashMap<>();
        item.getModifierGroups().forEach(g -> existing.put(g.getId(), g));
        List<ModifierGroup> result = new ArrayList<>();
        int gi = 0;
        for (GroupUpsert gu : wanted) {
            if (gu.maxSelect() < 1) {
                throw ApiException.badRequest("Each option group must allow at least one choice.");
            }
            ModifierGroup g = gu.id() != null && existing.containsKey(gu.id()) ? existing.get(gu.id()) : new ModifierGroup();
            g.setMenuItem(item);
            g.setName(gu.name().trim());
            g.setRequired(gu.required());
            g.setMaxSelect(gu.maxSelect());
            g.setSortOrder(gi++);
            Map<Long, ModifierOption> existingOpts = new HashMap<>();
            g.getOptions().forEach(o -> existingOpts.put(o.getId(), o));
            List<ModifierOption> opts = new ArrayList<>();
            int oi = 0;
            for (OptionUpsert ou : gu.options()) {
                ModifierOption o = ou.id() != null && existingOpts.containsKey(ou.id()) ? existingOpts.get(ou.id()) : new ModifierOption();
                o.setGroup(g);
                o.setName(ou.name().trim());
                o.setPriceDelta(ou.priceDelta().setScale(2, java.math.RoundingMode.HALF_UP));
                o.setSortOrder(oi++);
                if (ou.ingredientId() != null && ou.ingredientQuantity() != null && ou.ingredientQuantity().signum() > 0) {
                    o.setIngredient(ingredients.findById(ou.ingredientId())
                            .orElseThrow(() -> ApiException.badRequest("Unknown ingredient on option " + ou.name())));
                    o.setIngredientQuantity(ou.ingredientQuantity());
                } else {
                    o.setIngredient(null);
                    o.setIngredientQuantity(null);
                }
                opts.add(o);
            }
            g.getOptions().clear();
            g.getOptions().addAll(opts);
            result.add(g);
        }
        item.getModifierGroups().clear();
        item.getModifierGroups().addAll(result);
    }

    private void syncRecipe(MenuItem item, List<RecipeUpsert> wanted) {
        Set<Long> seen = new HashSet<>();
        List<RecipeLine> lines = new ArrayList<>();
        for (RecipeUpsert ru : wanted) {
            if (!seen.add(ru.ingredientId())) {
                throw ApiException.badRequest("Each ingredient can appear only once in a recipe.");
            }
            RecipeLine line = item.getRecipe().stream()
                    .filter(r -> Objects.equals(r.getIngredient().getId(), ru.ingredientId()))
                    .findFirst().orElseGet(RecipeLine::new);
            line.setMenuItem(item);
            line.setIngredient(ingredients.findById(ru.ingredientId())
                    .orElseThrow(() -> ApiException.badRequest("Unknown ingredient in recipe.")));
            line.setQuantity(ru.quantity());
            lines.add(line);
        }
        item.getRecipe().clear();
        item.getRecipe().addAll(lines);
    }

    @Transactional
    public CategoryDto saveCategory(Long id, CategoryUpsert req, User manager) {
        Category c = id == null ? new Category()
                : categories.findById(id).orElseThrow(() -> ApiException.notFound("Category not found."));
        c.setName(req.name().trim());
        c.setSortOrder(req.sortOrder());
        categories.save(c);
        audit.record(manager, id == null ? "CATEGORY_CREATED" : "CATEGORY_UPDATED", c.getName());
        return new CategoryDto(c.getId(), c.getName(), c.getSortOrder(), id == null ? 0 : items.countByCategoryId(id));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
