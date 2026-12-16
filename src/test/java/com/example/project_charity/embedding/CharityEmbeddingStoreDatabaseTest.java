package com.example.project_charity.embedding;

import com.example.project_charity.embedding.CharityEmbeddingStore.CharityMatch;
import com.example.project_charity.model.Charity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

// Runs on the project-charity-test database (needs pgvector); each test is rolled back.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(CharityEmbeddingStore.class)
class CharityEmbeddingStoreDatabaseTest {

    static final long DOGS = 9_100_001L;
    static final long CATS = 9_100_002L;
    static final long TREES = 9_100_003L;

    @Autowired
    private CharityEmbeddingStore store;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TestEntityManager entityManager;

    @BeforeEach
    void setUp() {
        add(DOGS, "DOGS RESCUE", "[1,0,0]");
        add(CATS, "CATS HOME", "[0.8,0.6,0]");
        add(TREES, "TREE TRUST", "[0,0,1]");
        entityManager.flush();
    }

    // charity_embeddings is halfvec(512); the rest of each vector is zeros
    private void add(long number, String name, String firstThree) {
        Charity charity = new Charity(null, name, number, 0);
        charity.setLatestIncome(1_200_000L);
        entityManager.persist(charity);
        jdbc.update("""
                        INSERT INTO charity_embeddings (charity_number, model, embedding, activities, tags)
                        VALUES (?, 'test-model', ?::halfvec, ?, ?)""",
                number, pad(firstThree), "What " + name.toLowerCase() + " does.", "Animals");
    }

    private static String pad(String firstThree) {
        return firstThree.substring(0, firstThree.length() - 1) + ",0".repeat(509) + "]";
    }

    private static float[] query(float... firstThree) {
        float[] v = new float[512];
        System.arraycopy(firstThree, 0, v, 0, firstThree.length);
        return v;
    }

    @Test
    void returnsTheNearestCharitiesNearestFirstWithDisplayNames() {
        List<CharityMatch> matches = store.nearest(query(1, 0.1f, 0), "test-model", 2);

        assertThat(matches).extracting(CharityMatch::charityNumber).containsExactly(DOGS, CATS);
        assertThat(matches.getFirst().name()).isEqualTo("Dogs Rescue");
        assertThat(matches.getFirst().similarity()).isCloseTo(0.995, within(0.01));
        assertThat(matches.get(1).vector()).hasSize(512);
        assertThat(matches.get(1).vector()[1]).isCloseTo(0.6f, within(0.01f));
        assertThat(matches.getFirst().activities()).isEqualTo("What dogs rescue does.");
        assertThat(matches.getFirst().tags()).isEqualTo("Animals");
        assertThat(matches.getFirst().latestIncome()).isEqualTo(1_200_000L);
    }

    @Test
    void onlyComparesVectorsFromTheSameModel() {
        assertThat(store.nearest(query(1, 0, 0), "another-model", 5)).isEmpty();
        assertThat(store.hasEmbeddings("test-model")).isTrue();
        assertThat(store.hasEmbeddings("another-model")).isFalse();
    }
}
