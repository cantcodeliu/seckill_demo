-- Allow one user to buy the same seckill goods multiple times.
-- Use request_id as the idempotency key for duplicate MQ message consumption.

ALTER TABLE `sk_order`
  DROP INDEX `u_uid_gid`;

ALTER TABLE `sk_order`
  ADD COLUMN `request_id` varchar(64) DEFAULT NULL AFTER `goods_id`;

UPDATE `sk_order`
SET `request_id` = CONCAT('legacy-', `id`)
WHERE `request_id` IS NULL;

ALTER TABLE `sk_order`
  MODIFY COLUMN `request_id` varchar(64) NOT NULL;

ALTER TABLE `sk_order`
  ADD UNIQUE KEY `u_request_id` (`request_id`) USING BTREE;
