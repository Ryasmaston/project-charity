package com.example.project_charity.service;

import com.example.project_charity.model.CharityLogo;
import com.example.project_charity.model.CharityLogo.Status;
import com.example.project_charity.repository.CharityLogoRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CharityLogoServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T12:00:00Z");

    private final CharityLogoRepository repository = mock(CharityLogoRepository.class);
    private final CharityLogoFinder finder = mock(CharityLogoFinder.class);
    private final ExecutorService pool = CharityLogoService.newPool();
    private final CharityLogoService service = new CharityLogoService(repository, finder,
            Clock.fixed(NOW, ZoneOffset.UTC), true, 90, 30, pool);

    // Holds every fetch until a test releases it, so fetches are still running when the test asks again
    private final CountDownLatch release = new CountDownLatch(1);

    @AfterEach
    void stopPool() {
        release.countDown();
        pool.shutdownNow();
    }

    private void fetchesWaitForRelease(CountDownLatch started) {
        when(finder.find(any())).thenAnswer(call -> {
            started.countDown();
            release.await();
            return CharityLogoFinder.Result.of(Status.NONE);
        });
    }

    /** Lets every queued fetch finish, so what they stored can be checked. */
    private void finishFetches() throws InterruptedException {
        release.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void unknownCharityQueuesOneFetch() throws InterruptedException {
        when(repository.findWebsite(202918L)).thenReturn(Optional.of("https://www.oxfam.org.uk"));
        CountDownLatch started = new CountDownLatch(1);
        fetchesWaitForRelease(started);

        assertThat(service.logoFor(202918L)).isEmpty();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(service.logoFor(202918L)).isEmpty();
        finishFetches();

        verify(finder, times(1)).find("https://www.oxfam.org.uk");
        verify(repository).save(argThat(logo -> logo.getRegisteredNumber() == 202918L
                && logo.getStatus() == Status.NONE && logo.getFetchedAt().equals(NOW)));
    }

    @ParameterizedTest(name = "NONE fetched {0} days ago: fetched again = {1}")
    @CsvSource({"29, false", "31, true"})
    void noneIsRetriedOnlyAfter30Days(int daysAgo, boolean fetchedAgain) throws InterruptedException {
        when(repository.findById(202918L)).thenReturn(Optional.of(
                new CharityLogo(202918L, null, null, Status.NONE, NOW.minus(Duration.ofDays(daysAgo)))));
        when(finder.find(any())).thenReturn(CharityLogoFinder.Result.of(Status.NONE));

        assertThat(service.logoFor(202918L)).map(CharityLogo::getStatus).contains(Status.NONE);
        finishFetches();

        verify(finder, times(fetchedAgain ? 1 : 0)).find(any());
    }

    @Test
    void fullQueueSkipsTheExtraRequestAndStoresNothingForIt() throws InterruptedException {
        CountDownLatch bothThreadsBusy = new CountDownLatch(2);
        fetchesWaitForRelease(bothThreadsBusy);
        // 2 running and 200 waiting fill the pool
        for (long number = 1; number <= 202; number++) {
            service.logoFor(number);
        }
        assertThat(bothThreadsBusy.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(service.logoFor(203L)).isEmpty();
        finishFetches();

        verify(finder, times(202)).find(any());
        verify(repository, times(202)).save(any());
        verify(repository, never()).save(argThat(logo -> logo.getRegisteredNumber() == 203L));
    }
}
