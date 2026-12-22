-- V15: MySQL unique index cho phép nhiều NULL nhưng chỉ một dòng cho mỗi owner_id khác NULL.
CREATE TEMPORARY TABLE company_owner_v15_precheck (owner_id BIGINT PRIMARY KEY);
-- INSERT sẽ dừng vì duplicate key nếu dữ liệu hiện tại đã có một owner sở hữu nhiều company.
INSERT INTO company_owner_v15_precheck(owner_id)
SELECT owner_id FROM companies WHERE owner_id IS NOT NULL;
DROP TEMPORARY TABLE company_owner_v15_precheck;

SET @create_owner_index := IF(
    EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE() AND table_name = 'companies'
          AND index_name = 'UX_companies_owner_id'
    ),
    'SELECT 1',
    'CREATE UNIQUE INDEX UX_companies_owner_id ON companies(owner_id)'
);
PREPARE owner_index_stmt FROM @create_owner_index;
EXECUTE owner_index_stmt;
DEALLOCATE PREPARE owner_index_stmt;
