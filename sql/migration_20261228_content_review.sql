-- 复审级内容：先发后审时照常展示，同时进入人工复核队列。
-- 仅需在已有数据库上执行一次；新库直接使用 schema.sql 即可。

ALTER TABLE t_post
  ADD COLUMN review_status TINYINT NOT NULL DEFAULT 0
    COMMENT '人工复核：0无需 1待复核 2已通过 3已驳回' AFTER audit_hits,
  ADD KEY idx_post_review (review_status, id);

ALTER TABLE t_item
  ADD COLUMN review_status TINYINT NOT NULL DEFAULT 0
    COMMENT '人工复核：0无需 1待复核 2已通过 3已驳回' AFTER audit_hits,
  ADD KEY idx_item_review (review_status, id);

-- 旧逻辑下已经发布、但机审判为复审级的动态/商品，补进待复核队列。
UPDATE t_post
   SET review_status = 1
 WHERE audit_level >= 2
   AND status IN (0, 1)
   AND review_status = 0;

UPDATE t_item
   SET review_status = 1
 WHERE audit_level >= 2
   AND status IN (0, 1, 2, 3, 4)
   AND review_status = 0;
