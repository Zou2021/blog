ALTER TABLE mayday_link
    ADD COLUMN link_sort INT NOT NULL DEFAULT 1 COMMENT '排序值，越大越靠前';

-- Preserve NULL for historical rows with no recorded creation date.
ALTER TABLE mayday_link
    ADD COLUMN link_created_at DATETIME(6) NULL COMMENT '创建时间，历史记录可能缺失';

-- Timestamp both new admin entries and newly approved applications.
ALTER TABLE mayday_link
    MODIFY COLUMN link_created_at DATETIME(6) NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间，历史记录可能缺失';
