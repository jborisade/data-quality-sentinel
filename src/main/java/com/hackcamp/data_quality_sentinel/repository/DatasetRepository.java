package com.hackcamp.data_quality_sentinel.repository;

import com.hackcamp.data_quality_sentinel.model.DatasetProfile;
import com.hackcamp.data_quality_sentinel.model.DatasetSummary;
import com.hackcamp.data_quality_sentinel.model.ProfileColumn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

@Repository
public class DatasetRepository {

    private final JdbcTemplate jdbcTemplate;

    public DatasetRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Long saveDataset(
            Long userId,
            String filename,
            String fileHash) {

        String sql = """
                INSERT INTO datasets (user_id, filename, file_hash)
                VALUES (?, ?, ?)
                """;

        KeyHolder keyHolder = new GeneratedKeyHolder();

        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    sql,
                    Statement.RETURN_GENERATED_KEYS
            );

            statement.setLong(1, userId);
            statement.setString(2, filename);
            statement.setString(3, fileHash);

            return statement;
        }, keyHolder);

        if (keyHolder.getKey() == null) {
            throw new IllegalStateException(
                    "Failed to generate dataset ID."
            );
        }

        return keyHolder.getKey().longValue();
    }

    /**
     * Returns only datasets owned by the supplied authenticated user.
     *
     * The latest score comes from the most recently completed run. A run is
     * considered completed only when its status is COMPLETED and completed_at
     * is set. The subquery keeps this to one database round-trip for the list.
     */
    public List<DatasetSummary> findSummariesByUserId(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("A user ID is required to list datasets.");
        }

        String sql = """
                SELECT
                    d.id,
                    d.filename AS name,
                    d.row_count,
                    d.created_at,
                    (
                        SELECT r.quality_score
                        FROM runs r
                        WHERE r.dataset_id = d.id
                          AND r.status = 'COMPLETED'
                          AND r.completed_at IS NOT NULL
                        ORDER BY r.completed_at DESC, r.id DESC
                        LIMIT 1
                    ) AS latest_score
                FROM datasets d
                WHERE d.user_id = ?
                ORDER BY d.created_at DESC, d.id DESC
                """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            Timestamp createdAt = rs.getTimestamp("created_at");
            BigDecimal latestScore = rs.getBigDecimal("latest_score");

            return new DatasetSummary(
                    rs.getLong("id"),
                    rs.getString("name"),
                    rs.getInt("row_count"),
                    createdAt == null ? null : createdAt.toInstant(),
                    latestScore
            );
        }, userId);
    }

    /**
     * Returns the dataset's profile shell only when the supplied user owns it.
     * An empty Optional deliberately covers both a missing dataset and a
     * dataset owned by somebody else, so the API does not disclose its existence.
     */
    public Optional<DatasetProfile> findProfileByIdAndUserId(Long datasetId, Long userId) {
        if (datasetId == null || datasetId <= 0 || userId == null || userId <= 0) {
            return Optional.empty();
        }

        String datasetSql = """
                SELECT id, filename, row_count
                FROM datasets
                WHERE id = ? AND user_id = ?
                """;

        List<DatasetProfile> matchingDatasets = jdbcTemplate.query(
                datasetSql,
                (rs, rowNum) -> new DatasetProfile(
                        rs.getLong("id"),
                        rs.getString("filename"),
                        rs.getInt("row_count"),
                        List.of()
                ),
                datasetId,
                userId
        );

        if (matchingDatasets.isEmpty()) {
            return Optional.empty();
        }

        DatasetProfile dataset = matchingDatasets.get(0);
        List<ProfileColumn> columns = findProfileColumnsByDatasetId(datasetId);

        return Optional.of(new DatasetProfile(
                dataset.datasetId(),
                dataset.name(),
                dataset.rowCount(),
                columns
        ));
    }

    /**
     * Reads only the stored CSV header metadata. It does not use header text
     * as SQL, table, or column identifiers.
     */
    private List<ProfileColumn> findProfileColumnsByDatasetId(Long datasetId) {
        String sql = """
                SELECT column_name, data_type
                FROM dataset_columns
                WHERE dataset_id = ?
                ORDER BY column_index ASC
                """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            String storedType = rs.getString("data_type");
            String type = storedType == null || storedType.isBlank()
                    ? "unknown"
                    : storedType;

            // Counts and min/max are intentionally null in Chunk 1. Later
            // profiling chunks will calculate these from the raw dataset.
            return new ProfileColumn(
                    rs.getString("column_name"),
                    type,
                    null,
                    null,
                    null,
                    null
            );
        }, datasetId);
    }

    /**
     * Deletes any column metadata created for a failed import. Ownership is
     * checked against the parent dataset where a user ID is available.
     */
    public int deleteDatasetColumns(Long datasetId, Long userId) {
        if (datasetId == null || datasetId <= 0) {
            throw new IllegalArgumentException("Invalid dataset ID.");
        }

        if (userId == null) {
            return jdbcTemplate.update(
                    "DELETE FROM dataset_columns WHERE dataset_id = ?",
                    datasetId
            );
        }

        String sql = """
                DELETE dc
                FROM dataset_columns dc
                INNER JOIN datasets d ON d.id = dc.dataset_id
                WHERE dc.dataset_id = ? AND d.user_id = ?
                """;
        return jdbcTemplate.update(sql, datasetId, userId);
    }

    /**
     * Deletes the failed dataset row. The generated ID is always supplied by
     * this service; when available, the authenticated owner is also enforced.
     */
    public int deleteDataset(Long datasetId, Long userId) {
        if (datasetId == null || datasetId <= 0) {
            throw new IllegalArgumentException("Invalid dataset ID.");
        }

        if (userId == null) {
            return jdbcTemplate.update("DELETE FROM datasets WHERE id = ?", datasetId);
        }
        return jdbcTemplate.update(
                "DELETE FROM datasets WHERE id = ? AND user_id = ?",
                datasetId,
                userId
        );
    }

    public void updateDatasetCounts(Long datasetId, int rowCount, int columnCount) {
        String sql = "UPDATE datasets SET row_count = ?, column_count = ? WHERE id = ?";
        jdbcTemplate.update(sql, rowCount, columnCount, datasetId);
    }

}
