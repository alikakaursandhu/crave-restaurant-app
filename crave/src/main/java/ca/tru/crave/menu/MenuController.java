package ca.tru.crave.menu;

import ca.tru.crave.common.PageDto;
import ca.tru.crave.menu.MenuDtos.CategoryDto;
import ca.tru.crave.menu.MenuDtos.CategoryUpsert;
import ca.tru.crave.menu.MenuDtos.MenuItemDto;
import ca.tru.crave.menu.MenuDtos.MenuItemUpsert;
import ca.tru.crave.user.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MenuController {

    private final MenuService menu;
    private final CurrentUser currentUser;

    public MenuController(MenuService menu, CurrentUser currentUser) {
        this.menu = menu;
        this.currentUser = currentUser;
    }

    // Public menu - guests can browse but must sign in to order.

    @GetMapping("/api/public/menu")
    public PageDto<MenuItemDto> browse(@RequestParam(required = false) String q,
                                       @RequestParam(required = false) Long categoryId,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "12") int size) {
        return menu.browse(q, categoryId, page, size);
    }

    @GetMapping("/api/public/menu/{id}")
    public MenuItemDto item(@PathVariable Long id) {
        return menu.get(id, false);
    }

    @GetMapping("/api/public/categories")
    public List<CategoryDto> categories() {
        return menu.categories();
    }

    @GetMapping("/api/public/popular")
    public List<MenuItemDto> popular(@RequestParam(defaultValue = "6") int limit) {
        return menu.popular(Math.min(Math.max(limit, 1), 12));
    }

    // Manager menu management.

    @GetMapping("/api/manager/menu")
    public PageDto<MenuItemDto> adminList(@RequestParam(required = false) String q,
                                          @RequestParam(required = false) Long categoryId,
                                          @RequestParam(defaultValue = "false") boolean includeArchived,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return menu.adminList(q, categoryId, includeArchived, page, size);
    }

    @GetMapping("/api/manager/menu/{id}")
    public MenuItemDto adminGet(@PathVariable Long id) {
        return menu.get(id, true);
    }

    @PostMapping("/api/manager/menu")
    public MenuItemDto create(@Valid @RequestBody MenuItemUpsert req) {
        return menu.create(req, currentUser.get());
    }

    @PutMapping("/api/manager/menu/{id}")
    public MenuItemDto update(@PathVariable Long id, @Valid @RequestBody MenuItemUpsert req) {
        return menu.update(id, req, currentUser.get());
    }

    @PostMapping("/api/manager/menu/{id}/status")
    public MenuItemDto status(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return menu.setStatus(id, MenuItemStatus.valueOf(body.getOrDefault("status", "ACTIVE")), currentUser.get());
    }

    @PostMapping("/api/manager/categories")
    public CategoryDto createCategory(@Valid @RequestBody CategoryUpsert req) {
        return menu.saveCategory(null, req, currentUser.get());
    }

    @PutMapping("/api/manager/categories/{id}")
    public CategoryDto updateCategory(@PathVariable Long id, @Valid @RequestBody CategoryUpsert req) {
        return menu.saveCategory(id, req, currentUser.get());
    }
}
