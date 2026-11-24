package threet.coffee.cart.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "cart_items")
public class CartItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(nullable = false) public Long userId;
    @Column(nullable = false) public Long productId;
    @Column(nullable = false, length = 500) public String options;
    @Column(nullable = false, length = 64) public String optionsHash;
    @Column(nullable = false) public int quantity;
}
