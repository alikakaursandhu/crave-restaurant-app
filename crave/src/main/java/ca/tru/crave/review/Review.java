package ca.tru.crave.review;

import ca.tru.crave.order.CustomerOrder;
import ca.tru.crave.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/**
 * One review per completed order (unique order_id). The customer's rating and text are never
 * edited by staff; managers may only add a reply (Common FR 2).
 */
@Entity
@Table(name = "reviews")
@Getter
@Setter
public class Review {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    private CustomerOrder order;

    @ManyToOne(optional = false)
    private User customer;

    @Column(nullable = false)
    private int rating;

    @Column(name = "comment_text", length = 500)
    private String comment;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(length = 500)
    private String managerReply;

    @Column(length = 120)
    private String repliedBy;

    private Instant repliedAt;
}
