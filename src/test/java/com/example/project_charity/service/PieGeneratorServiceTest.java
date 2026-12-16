package com.example.project_charity.service;

import com.example.project_charity.embedding.CharityEmbeddingStore;
import com.example.project_charity.embedding.CharityEmbeddingStore.CharityMatch;
import com.example.project_charity.embedding.EmbeddingUnavailableException;
import com.example.project_charity.embedding.VoyageClient;
import com.example.project_charity.service.PieGeneratorService.DraftSlice;
import com.example.project_charity.service.PieGeneratorService.PieDraft;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PieGeneratorServiceTest {

    private static final String PARAGRAPH = "I care about animal rescue and rehoming dogs and cats in the UK";

    private final VoyageClient voyage = mock(VoyageClient.class);
    private final CharityEmbeddingStore store = mock(CharityEmbeddingStore.class);
    private final PieGeneratorService service = new PieGeneratorService(voyage, store, true);

    @BeforeEach
    void setUp() {
        when(voyage.configured()).thenReturn(true);
        when(voyage.model()).thenReturn("voyage-4-lite");
        when(voyage.embedQuery(anyString())).thenReturn(new float[]{1, 0, 0});
    }

    private static CharityMatch match(long id, double similarity, float... vector) {
        return new CharityMatch(id, 100_000 + id, "Charity " + id, similarity, vector);
    }

    @Test
    void picksGoodMatchesWithPercentagesSummingTo100BiggestFirst() {
        when(store.nearest(any(), anyString(), anyInt())).thenReturn(List.of(
                match(1, 0.60f, 1, 0, 0), match(2, 0.55, 0, 1, 0), match(3, 0.50, 0, 0, 1)));

        PieDraft draft = service.generate(PARAGRAPH);

        assertThat(draft.slices()).extracting(DraftSlice::charityId).containsExactly(1L, 2L, 3L);
        assertThat(draft.slices().stream().mapToInt(DraftSlice::percentage).sum()).isEqualTo(100);
        assertThat(draft.slices().getFirst().percentage()).isGreaterThan(draft.slices().getLast().percentage());
        assertThat(draft.name()).isEqualTo("I care about animal rescue");
    }

    @Test
    void skipsACharityAlmostIdenticalToOneAlreadyPicked() {
        // 2 is nearly the same vector as 1; 3 is a little less relevant but different
        when(store.nearest(any(), anyString(), anyInt())).thenReturn(List.of(
                match(1, 0.60, 1, 0, 0), match(2, 0.59, 1, 0.01f, 0), match(3, 0.55, 0, 1, 0)));

        List<CharityMatch> picked = PieGeneratorService.pick(store.nearest(null, "", 0));

        assertThat(picked).extracting(CharityMatch::charityId).startsWith(1L, 3L);
    }

    @Test
    void neverPicksMoreThanFive() {
        List<CharityMatch> many = java.util.stream.LongStream.rangeClosed(1, 10)
                .mapToObj(i -> match(i, 0.6, (float) i, 1, 0)).toList();

        assertThat(PieGeneratorService.pick(many)).hasSize(PieGeneratorService.MAX_SLICES);
    }

    @Test
    void leavesOutWeakMatches() {
        List<CharityMatch> picked = PieGeneratorService.pick(List.of(
                match(1, 0.60, 1, 0, 0), match(2, 0.40, 0, 1, 0), match(3, 0.20, 0, 0, 1)));

        assertThat(picked).extracting(CharityMatch::charityId).containsExactly(1L);
    }

    @Test
    void saysSoWhenFewerThanTwoCharitiesMatch() {
        when(store.nearest(any(), anyString(), anyInt())).thenReturn(List.of(match(1, 0.2, 1, 0, 0)));

        assertThatThrownBy(() -> service.generate(PARAGRAPH))
                .isInstanceOf(InvalidPieException.class)
                .hasMessageContaining("couldn't find");
    }

    @Test
    void rejectsTooShortAParagraphWithoutCallingVoyage() {
        assertThatThrownBy(() -> service.generate("dogs")).isInstanceOf(InvalidPieException.class);
        verify(voyage, never()).embedQuery(anyString());
    }

    @Test
    void isUnavailableWhenTurnedOffOrVoyageFailsOrNothingIsLoaded() {
        assertThatThrownBy(() -> new PieGeneratorService(voyage, store, false).generate(PARAGRAPH))
                .isInstanceOf(PieGeneratorUnavailableException.class);

        when(voyage.embedQuery(anyString())).thenThrow(new EmbeddingUnavailableException("429"));
        assertThatThrownBy(() -> service.generate(PARAGRAPH)).isInstanceOf(PieGeneratorUnavailableException.class);

        doReturn(new float[]{1, 0, 0}).when(voyage).embedQuery(anyString());
        when(store.nearest(any(), anyString(), anyInt())).thenReturn(List.of());
        when(store.hasEmbeddings("voyage-4-lite")).thenReturn(false);
        assertThatThrownBy(() -> service.generate(PARAGRAPH))
                .isInstanceOf(PieGeneratorUnavailableException.class)
                .hasMessageContaining("no charity data");
    }

    @Test
    void percentagesAlwaysSumTo100AndAreAtLeastOne() {
        double[][] cases = {
                {0.5, 0.5, 0.5}, {0.6, 0.59, 0.58, 0.57, 0.56}, {0.9, 0.3}, {0.9, 0.3, 0.3, 0.3, 0.3},
                {0.5}, {0.51, 0.5, 0.5},
        };
        for (double[] similarities : cases) {
            int[] result = PieGeneratorService.percentages(similarities);
            assertThat(Arrays.stream(result).sum()).as(Arrays.toString(similarities)).isEqualTo(100);
            assertThat(Arrays.stream(result).min().orElseThrow()).as(Arrays.toString(similarities)).isGreaterThanOrEqualTo(1);
        }
        assertThat(PieGeneratorService.percentages(new double[]{0.5, 0.5, 0.5})).containsExactly(34, 33, 33);
    }

    @Test
    void draftSlicesCarryWhatThePreviewShows() {
        when(store.nearest(any(), anyString(), anyInt())).thenReturn(List.of(
                new CharityMatch(1, 219099, "Rspca", 0.6, new float[]{1, 0, 0},
                        "Rescuing animals.", "Animals, Children and young people", 150_000_000L),
                new CharityMatch(2, 203644, "Cats Protection", 0.58, new float[]{0, 1, 0}, null, null, null)));

        PieDraft draft = service.generate(PARAGRAPH);

        DraftSlice rspca = draft.slices().getFirst();
        assertThat(rspca.charityNumber()).isEqualTo(219099);
        assertThat(rspca.activities()).isEqualTo("Rescuing animals.");
        assertThat(rspca.tags()).containsExactly("Animals", "Children and young people");
        assertThat(rspca.latestIncome()).isEqualTo(150_000_000L);
        assertThat(draft.slices().get(1).tags()).isEmpty();
    }

    @Test
    void suggestedNameIsTheFirstFewWords() {
        assertThat(PieGeneratorService.suggestedName("helping kids, in coastal towns, get into sport!"))
                .isEqualTo("Helping kids in coastal towns");
        assertThat(PieGeneratorService.suggestedName("!!!")).isEqualTo("My generated pie");
    }
}
