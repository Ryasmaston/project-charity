package com.example.project_charity.embedding;

import com.example.project_charity.model.CharityNames;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Nearest charities to a vector, from charity_embeddings (V21__charity_embeddings.sql), which is loaded offline
 * (scripts/embeddings). pgvector's halfvec goes over JDBC as its text form, e.g. "[0.1,-0.2]".
 */
@Repository
public class CharityEmbeddingStore {

    /**
     * A charity near the query. similarity is cosine similarity (1 = same direction); vector is the charity's own.
     * activities, tags (e.g. "Animals, Children and young people") and latestIncome (pounds) may be null.
     */
    public record CharityMatch(long charityId, long charityNumber, String name, double similarity, float[] vector,
                               String activities, String tags, Long latestIncome) {

        public CharityMatch(long charityId, long charityNumber, String name, double similarity, float[] vector) {
            this(charityId, charityNumber, name, similarity, vector, null, null, null);
        }
    }

    private final JdbcTemplate jdbc;

    public CharityEmbeddingStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Whether any vectors made with this model have been loaded. */
    public boolean hasEmbeddings(String model) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM charity_embeddings WHERE model = ?)", Boolean.class, model));
    }

    /** The k nearest charities by cosine distance, nearest first, among vectors made with this model. */
    public List<CharityMatch> nearest(float[] query, String model, int k) {
        // Order by the expression itself so the HNSW index can be used
        return jdbc.query("""
                        SELECT c.id, c.charity_number, c.name, 1 - (e.embedding <=> ?::halfvec) AS similarity,
                               e.embedding::text AS embedding, e.activities, e.tags, c.latest_income
                        FROM charity_embeddings e
                        JOIN charities c ON c.charity_number = e.charity_number
                        WHERE e.model = ?
                        ORDER BY e.embedding <=> ?::halfvec
                        LIMIT ?
                        """,
                (rs, i) -> new CharityMatch(rs.getLong("id"), rs.getLong("charity_number"),
                        CharityNames.display(rs.getString("name")), rs.getDouble("similarity"),
                        parse(rs.getString("embedding")), rs.getString("activities"), rs.getString("tags"),
                        rs.getObject("latest_income", Long.class)),
                toText(query), model, toText(query), k);
    }

    static String toText(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 8).append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        return sb.append(']').toString();
    }

    static float[] parse(String text) {
        String body = text.substring(1, text.length() - 1);
        if (body.isBlank()) {
            return new float[0];
        }
        String[] parts = body.split(",");
        float[] vector = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            vector[i] = Float.parseFloat(parts[i]);
        }
        return vector;
    }
}
