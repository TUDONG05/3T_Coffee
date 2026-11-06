-- V1: Create categories and products tables
CREATE TABLE categories (
    id      BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name    VARCHAR(100) NOT NULL,
    slug    VARCHAR(100) NOT NULL UNIQUE,
    display_order INT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE products (
    id           BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    category_id  BIGINT NOT NULL,
    name         VARCHAR(200) NOT NULL,
    slug         VARCHAR(200) NOT NULL UNIQUE,
    description  TEXT,
    price        INT NOT NULL COMMENT 'VND, integer',
    image_url    VARCHAR(500),
    available    TINYINT(1) NOT NULL DEFAULT 1,
    display_order INT NOT NULL DEFAULT 0,
    created_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_product_category FOREIGN KEY (category_id) REFERENCES categories(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Seed categories
INSERT INTO categories (name, slug, display_order) VALUES
    ('Cà Phê', 'ca-phe', 1),
    ('Trà', 'tra', 2),
    ('Đồ Uống Khác', 'do-uong-khac', 3),
    ('Combo', 'combo', 4),
    ('Đồ Ăn', 'do-an', 5);

-- Seed products
INSERT INTO products (category_id, name, slug, description, price, image_url, available, display_order) VALUES
-- Cà Phê (id=1)
(1, 'Cà Phê Đen Đá', 'ca-phe-den-da', 'Cà phê đen truyền thống pha phin, thêm đá lạnh. Vị đậm đà, nguyên chất.', 29000, NULL, 1, 1),
(1, 'Cà Phê Sữa Đá', 'ca-phe-sua-da', 'Cà phê phin pha với sữa đặc, thêm đá. Ngọt dịu, béo nhẹ.', 10000, NULL, 1, 2),
(1, 'Cà Phê Trứng', 'ca-phe-trung', 'Cà phê phin kết hợp lớp kem trứng mịn màng bên trên. Độc đáo, thơm ngậy.', 45000, NULL, 1, 3),
(1, 'Bạc Xỉu', 'bac-xiu', 'Cà phê nhạt, nhiều sữa đặc, thêm đá. Phù hợp cho người mới uống cà phê.', 35000, NULL, 1, 4),
(1, 'Cà Phê Muối', 'ca-phe-muoi', 'Cà phê phin phủ lớp kem muối bên trên. Vị ngọt mặn hài hòa, đang hot.', 49000, NULL, 1, 5),
(1, 'Cappuccino', 'cappuccino', 'Espresso với sữa tươi hấp và lớp bọt sữa dày mịn.', 55000, NULL, 1, 6),
(1, 'Latte', 'latte', 'Espresso pha cùng sữa tươi hấp nóng, vị nhẹ nhàng dễ uống.', 55000, NULL, 1, 7),
(1, 'Americano', 'americano', 'Espresso pha loãng với nước nóng. Vị đậm, không ngọt.', 45000, NULL, 1, 8),
(1, 'Macchiato', 'macchiato', 'Espresso với một chút sữa tươi, vị cân bằng.', 55000, NULL, 1, 9),
(1, 'Mocha', 'mocha', 'Espresso, siro chocolate, sữa tươi và whipping cream.', 60000, NULL, 1, 10),
-- Trà (id=2)
(2, 'Trà Sữa Trân Châu', 'tra-sua-tran-chau', 'Trà sữa thơm béo kết hợp cùng trân châu đen dẻo ngon.', 45000, NULL, 1, 1),
(2, 'Trà Đào Cam Sả', 'tra-dao-cam-sa', 'Trà xanh pha cùng đào, cam và sả tươi mát. Thơm nức mũi.', 40000, NULL, 1, 2),
(2, 'Trà Vải', 'tra-vai', 'Trà xanh ướp hương vải thiều, nhẹ nhàng thanh mát.', 40000, NULL, 1, 3),
(2, 'Trà Atiso', 'tra-atiso', 'Trà atiso mát lành, tốt cho sức khỏe, hỗ trợ tiêu hóa.', 25000, NULL, 1, 4),
(2, 'Chai Latte', 'chai-latte', 'Trà đen pha cùng sữa tươi hấp và hỗn hợp gia vị chai ấm nồng.', 55000, NULL, 1, 5),
-- Đồ Uống Khác (id=3)
(3, 'Sinh Tố Bơ', 'sinh-to-bo', 'Bơ sáp xay cùng sữa tươi và đá, béo ngậy, bổ dưỡng.', 50000, NULL, 1, 1),
(3, 'Nước Ép Cam', 'nuoc-ep-cam', 'Cam tươi ép nguyên chất, giàu vitamin C.', 35000, NULL, 1, 2),
(3, 'Soda Chanh Muối', 'soda-chanh-muoi', 'Nước soda pha chanh tươi và muối, cực kỳ giải khát.', 30000, NULL, 1, 3),
(3, 'Matcha Latte', 'matcha-latte', 'Bột matcha Nhật cao cấp pha cùng sữa tươi hấp.', 60000, NULL, 1, 4),
-- Combo (id=4)
(4, 'Viên Chiên', 'vien-chien', 'Combo gồm đồ uống tùy chọn và phần viên chiên giòn hấp dẫn.', 50000, NULL, 1, 1),
(4, 'Combo Cà Phê & Bánh', 'combo-ca-phe-banh', 'Một ly cà phê bất kỳ kết hợp một phần bánh tươi ngon.', 69000, NULL, 1, 2),
-- Đồ Ăn (id=5)
(5, 'Hướng Dương Vị Dừa', 'huong-duong-vi-dua', 'Bánh hướng dương nhân dừa thơm ngon, giòn tan.', 10000, NULL, 1, 1),
(5, 'Bánh Mì Nướng Bơ Tỏi', 'banh-mi-nuong-bo-toi', 'Bánh mì nướng giòn với bơ tỏi thơm, ăn kèm cà phê cực ngon.', 25000, NULL, 1, 2),
(5, 'Croissant', 'croissant', 'Bánh sừng bò bơ Pháp, lớp vỏ giòn rụm, bên trong mềm dẻo.', 35000, NULL, 1, 3);
