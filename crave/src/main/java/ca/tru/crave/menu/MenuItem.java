package ca.tru.crave.menu;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "menu_items")
@Getter
@Setter
public class MenuItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private Category category;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(nullable = false, length = 300)
    private String description;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    /** A food emoji used as a lightweight thumbnail. */
    @Column(nullable = false, length = 16)
    private String emoji;

    /** Comma separated allergens, shown to customers and on kitchen tickets. */
    @Column(length = 200)
    private String allergens;

    /** Comma separated dietary tags e.g. "Vegetarian,Spicy". */
    @Column(length = 100)
    private String tags;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private MenuItemStatus status = MenuItemStatus.ACTIVE;

    @Column(nullable = false)
    private int sortOrder;

    @OneToMany(mappedBy = "menuItem", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    private List<ModifierGroup> modifierGroups = new ArrayList<>();

    @OneToMany(mappedBy = "menuItem", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<RecipeLine> recipe = new ArrayList<>();

    private Instant updatedAt;

    @Column(length = 120)
    private String updatedBy;
}
