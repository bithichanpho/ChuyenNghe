-- V15: một owner chỉ được sở hữu một company; nhiều company chưa có owner vẫn hợp lệ.
DO $$
BEGIN
    IF EXISTS (
        SELECT owner_id FROM companies WHERE owner_id IS NOT NULL
        GROUP BY owner_id HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION 'Không thể tạo UX_companies_owner_id: đang có owner sở hữu nhiều company.';
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS UX_companies_owner_id
    ON companies(owner_id) WHERE owner_id IS NOT NULL;
