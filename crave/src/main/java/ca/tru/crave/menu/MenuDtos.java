package ca.tru.crave.menu;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public final class MenuDtos {

    private MenuDtos() {
    }

    public record OptionDto(Long id, String name, BigDecimal priceDelta, Long ingredientId, BigDecimal ingredientQuantity) {
    }

    public record GroupDto(Long id, String name, boolean required, int maxSelect, List<OptionDto> options) {
    }

    public record RecipeDto(Long ingredientId, String ingredientName, String unit, BigDecimal quantity) {
    }

    public record MenuItemDto(Long id, Long categoryId, String categoryName, String name, String description,
                              BigDecimal price, String emoji, String allergens, String tags, MenuItemStatus status,
                              boolean available, String unavailableReason, int sortOrder,
                              List<GroupDto> modifierGroups, List<RecipeDto> recipe) {
    }

    public record CategoryDto(Long id, String name, int sortOrder, long itemCount) {
    }

    public record CategoryUpsert(
            @NotBlank(message = "Category name is required.") @Size(max = 60) String name,
            @Min(0) @Max(999) int sortOrder) {
    }

    public record OptionUpsert(
            Long id,
            @NotBlank(message = "Option name is required.") @Size(max = 60) String name,
            @NotNull @DecimalMin(value = "-100.00") @DecimalMax(value = "100.00") BigDecimal priceDelta,
            Long ingredientId,
            @DecimalMin(value = "0.000") BigDecimal ingredientQuantity) {
    }

    public record GroupUpsert(
            Long id,
            @NotBlank(message = "Option group name is required.") @Size(max = 60) String name,
            boolean required,
            @Min(1) @Max(10) int maxSelect,
            @NotNull @Size(min = 1, message = "Each option group needs at least one option.") List<@Valid OptionUpsert> options) {
    }

    public record RecipeUpsert(@NotNull Long ingredientId,
                               @NotNull @DecimalMin(value = "0.001", message = "Recipe quantity must be positive.") BigDecimal quantity) {
    }

    public record MenuItemUpsert(
            @NotNull(message = "Choose a category.") Long categoryId,
            @NotBlank(message = "Item name is required.") @Size(max = 80) String name,
            @NotBlank(message = "Description is required.") @Size(max = 300) String description,
            @NotNull(message = "Price is required.") @DecimalMin(value = "0.50", message = "Price must be at least $0.50.")
            @DecimalMax(value = "500.00", message = "Price must be $500 or less.") BigDecimal price,
            @Size(max = 16) String emoji,
            @Size(max = 200) String allergens,
            @Size(max = 100) String tags,
            @Min(0) @Max(999) int sortOrder,
            List<@Valid GroupUpsert> modifierGroups,
            List<@Valid RecipeUpsert> recipe) {
    }
}
