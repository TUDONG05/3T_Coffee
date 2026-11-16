-- V2: Update categories and seed exact 18 products with full images from Tu's Coffee

INSERT INTO categories (name, slug, display_order)
VALUES ('Đá Xay', 'da-xay', 3)
ON DUPLICATE KEY UPDATE name = 'Đá Xay', display_order = 3;

UPDATE categories SET display_order = 4 WHERE slug = 'combo';
UPDATE categories SET display_order = 5 WHERE slug = 'do-an';

-- Clear dummy products and insert exact 18 products
DELETE FROM products;

INSERT INTO products (id, category_id, name, slug, description, price, image_url, available, display_order) VALUES
(37, (SELECT id FROM categories WHERE slug = 'do-an'), 'Hướng dương vị dừa', 'huong-duong-vi-dua', NULL, 10000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/37_bfae0202-CR192SoKyyJ8fNJWsRIneAQtONRnBz.jpg', 1, 1),
(38, (SELECT id FROM categories WHERE slug = 'combo'), 'Viên chiên', 'vien-chien', NULL, 50000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/38_adb54415-LeXBz0hymWB4NIhwyguVzwIZo6TI9U.jpeg', 1, 2),
(1, (SELECT id FROM categories WHERE slug = 'ca-phe'), 'Cà Phê Sữa Đá', 'ca-phe-sua-da', 'Cà phê Arabica hảo hạng pha phin, ngọt ngào với sữa đặc', 10000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/1_b7c4f41f-9qCZSLNnjIbJABkIqOqaum3lDeYnEG.jpg', 1, 3),
(2, (SELECT id FROM categories WHERE slug = 'ca-phe'), 'Cà Phê Đen Đá', 'ca-phe-den-da', 'Robusta Tây Nguyên nguyên chất, đậm vị mạnh mẽ', 29000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/2_5618c27f-EncQxS9DavnUqrKNkrQHbuS6CcxXuF.png', 1, 4),
(3, (SELECT id FROM categories WHERE slug = 'ca-phe'), 'Cà Phê Trứng', 'ca-phe-trung', 'Cà phê phủ lớp kem trứng béo mịn đặc trưng Hà Nội', 45000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/3_3665db9c-t5Ca8hXyV8EnrVPLmUSeCp9JXbhox5.png', 1, 5),
(5, (SELECT id FROM categories WHERE slug = 'ca-phe'), 'Latte', 'latte', 'Espresso nhẹ nhàng với sữa nóng mịn, ít đắng', 55000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/5_c17549ae-Unm6t6243b6AHuSmp6qn76QVX3mWJM.png', 1, 6),
(4, (SELECT id FROM categories WHERE slug = 'ca-phe'), 'Cappuccino', 'cappuccino', 'Espresso Ý kết hợp sữa nóng tạo bọt mịn hoàn hảo', 55000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/4_03ae47f0-psUDMf90D9YrxwncydeCzXemEKIFsE.png', 1, 7),
(6, (SELECT id FROM categories WHERE slug = 'ca-phe'), 'Americano', 'americano', 'Espresso đậm pha loãng với nước nóng, thanh sạch', 49000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/6_42a977be-y8oifRDyXXKfMGVA2U7PA4WHrK8Izr.png', 1, 8),
(7, (SELECT id FROM categories WHERE slug = 'ca-phe'), 'Mocha', 'mocha', 'Cà phê sô-cô-la hòa quyện sữa tươi và kem Chantilly', 59000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/7_3f3c1920-mK6VSkttFdgfjm5cf4kotyk0ozGVpj.jpeg', 1, 9),
(8, (SELECT id FROM categories WHERE slug = 'ca-phe'), 'Cold Brew Đá Muối', 'cold-brew-da-muoi', 'Ngâm lạnh 18 giờ, phủ muối hồng Himalaya', 65000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/8_1a443a12-FNsSFHjixN4k4lkpuFUy3PDkM5nsE6.png', 1, 10),
(9, (SELECT id FROM categories WHERE slug = 'ca-phe'), 'Espresso Tonic', 'espresso-tonic', 'Espresso đổ lên nước tonic vị chanh sảng khoái', 59000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/9_1798d1df-8KaQQoa0wxfJaljBK1JSQSlcT4sWRb.jpeg', 1, 11),
(10, (SELECT id FROM categories WHERE slug = 'ca-phe'), 'Cà Phê Dừa', 'ca-phe-dua', 'Cà phê sữa đặc kết hợp nước cốt dừa béo ngậy', 55000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/10_b8fbba77-RKuSiPjpkI0BZTkGzJToyVwxDvXnSX.jpg', 1, 12),
(31, (SELECT id FROM categories WHERE slug = 'tra'), 'Trà chanh', 'tra-chanh', NULL, 15000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/31_771a9f7a-oe1fVh3hGGF5pc51FFuoRJfGCODTFS.jpg', 1, 13),
(32, (SELECT id FROM categories WHERE slug = 'tra'), 'Trà đào', 'tra-dao', NULL, 25000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/32_699ed3f8-OWx0Fco3cYrEl8GaxXzz4daPqvXVZs.jpeg', 1, 14),
(33, (SELECT id FROM categories WHERE slug = 'tra'), 'Trà tắc', 'tra-tac', NULL, 10000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/33_d86ac2e8-9jVOnESt5pk2kiqm1zyZ8YT929QItT.jpg', 1, 15),
(34, (SELECT id FROM categories WHERE slug = 'da-xay'), 'Matcha đá xay', 'matcha-da-xay', NULL, 35000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/34_13bac5fb-LzRrWn2vYNWxjLu0fn6GzPAGoggiQW.png', 1, 16),
(35, (SELECT id FROM categories WHERE slug = 'da-xay'), 'Mocha đá xay', 'mocha-da-xay', NULL, 35000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/35_878b7a1a-eETZ8ytlUbJdG3U5iGz20zMEnHjmFJ.jpg', 1, 17),
(36, (SELECT id FROM categories WHERE slug = 'do-an'), 'Hướng dương nguyên bản', 'huong-duong-nguyen-ban', NULL, 10000, 'https://aolhriwsz2ptpam6.public.blob.vercel-storage.com/products/36_2d7aefe2-5ydG4r4UzNhjRqs6wEbQHu5mLNXFVw.jpeg', 1, 18);
