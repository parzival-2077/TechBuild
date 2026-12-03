-- Run only in a dedicated acceptance database. All inserted records roll back.
BEGIN;
INSERT INTO users(email,name,password_hash,role,active,token_version)
SELECT 'capacity-' || n || '@example.invalid','Capacity',repeat('x',60),'customer',true,0 FROM generate_series(1,50000) n;
INSERT INTO products(category,name,brand,description,price,stock,image,specs,active,source_id)
SELECT 'other','Capacity ' || n,'','',100,0,'','{}',false,'capacity-' || n FROM generate_series(1,10000) n;
SELECT count(*) >= 50000 AS users_capacity FROM users;
SELECT count(*) >= 10000 AS products_capacity FROM products;
ROLLBACK;
