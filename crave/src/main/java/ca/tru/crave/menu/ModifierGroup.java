package ca.tru.crave.menu;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** A set of choices for an item, e.g. "Size" (required, pick 1) or "Add-ons" (optional, pick up to 3). */
@Entity
@Table(name = "modifier_groups")
@Getter
@Setter
public class ModifierGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private MenuItem menuItem;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(nullable = false)
    private boolean required;

    @Column(nullable = false)
    private int maxSelect = 1;

    @Column(nullable = false)
    private int sortOrder;

    @OneToMany(mappedBy = "group", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    private List<ModifierOption> options = new ArrayList<>();
}
