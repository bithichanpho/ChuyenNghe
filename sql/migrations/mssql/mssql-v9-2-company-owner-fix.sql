/*
 * V9.2.1 — Chuẩn hoá ràng buộc owner_id của companies.
 *
 * Bản cũ có thể đã tạo UNIQUE constraint/index trực tiếp trên owner_id từ
 * @JoinColumn(unique = true). Ràng buộc đó không phù hợp vì company mới có thể
 * chưa có owner. Business rule đúng là: chỉ owner_id khác NULL mới phải unique.
 *
 * Chạy trên database ChuyenNghe sau khi đã chọn đúng database.
 */

IF OBJECT_ID(N'dbo.companies', N'U') IS NOT NULL
BEGIN
    DECLARE @dropSql nvarchar(max) = N'';

    ;WITH ownerUniqueIndexes AS (
        SELECT i.name,
               i.is_unique_constraint,
               COUNT(*) AS key_column_count
        FROM sys.indexes i
        JOIN sys.index_columns ic
          ON ic.object_id = i.object_id
         AND ic.index_id = i.index_id
        JOIN sys.columns c
          ON c.object_id = ic.object_id
         AND c.column_id = ic.column_id
        WHERE i.object_id = OBJECT_ID(N'dbo.companies')
          AND i.is_unique = 1
          AND i.is_primary_key = 0
          AND ic.is_included_column = 0
          AND c.name = N'owner_id'
        GROUP BY i.name, i.is_unique_constraint
    )
    SELECT @dropSql = @dropSql +
        CASE
            WHEN is_unique_constraint = 1
                THEN N'ALTER TABLE dbo.companies DROP CONSTRAINT ' + QUOTENAME(name) + N';'
            ELSE N'DROP INDEX ' + QUOTENAME(name) + N' ON dbo.companies;'
        END
    FROM ownerUniqueIndexes
    WHERE name <> N'UX_companies_owner_id'
      AND key_column_count = 1;

    IF @dropSql <> N''
        EXEC sp_executesql @dropSql;

    IF NOT EXISTS (
        SELECT 1
        FROM sys.indexes
        WHERE name = N'UX_companies_owner_id'
          AND object_id = OBJECT_ID(N'dbo.companies')
    )
    BEGIN
        CREATE UNIQUE INDEX UX_companies_owner_id
            ON dbo.companies(owner_id)
            WHERE owner_id IS NOT NULL;
    END
END;
GO
