package com.example.project_charity.service;

import com.example.project_charity.model.CharityLogo;
import com.example.project_charity.model.CharityLogo.Status;
import com.example.project_charity.repository.CharityLogoRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Charity logos for the circles, looked for on demand: asking for a logo that hasn't been looked for (or is due
 * again) starts a lookup in the background and answers "no logo yet" straight away, so the next visit gets it.
 * Nothing fetches logos in bulk; only GET /charities/{number}/logo calls this. Off under the test profile.
 */
@Service
public class CharityLogoService {

    private static final Logger log = LoggerFactory.getLogger(CharityLogoService.class);

    private static final int THREADS = 2;
    /** Lookups waiting for a thread; when full, more are skipped (not stored), and tried again on the next visit. */
    private static final int QUEUE_SIZE = 200;

    private final CharityLogoRepository repository;
    private final CharityLogoFinder finder;
    private final Clock clock;
    private final boolean fetchEnabled;
    private final Duration retryFound;
    private final Duration retryMissing;
    private final ExecutorService pool;
    /** Charities being looked up now, so the same charity is never fetched twice at once. */
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();

    @Autowired
    public CharityLogoService(CharityLogoRepository repository, CharityLogoFinder finder, Clock clock,
                              @Value("${charity.logos.fetch-enabled}") boolean fetchEnabled,
                              @Value("${charity.logos.retry-found-days}") int retryFoundDays,
                              @Value("${charity.logos.retry-missing-days}") int retryMissingDays) {
        this(repository, finder, clock, fetchEnabled, retryFoundDays, retryMissingDays, newPool());
    }

    CharityLogoService(CharityLogoRepository repository, CharityLogoFinder finder, Clock clock, boolean fetchEnabled,
                       int retryFoundDays, int retryMissingDays, ExecutorService pool) {
        this.repository = repository;
        this.finder = finder;
        this.clock = clock;
        this.fetchEnabled = fetchEnabled;
        this.retryFound = Duration.ofDays(retryFoundDays);
        this.retryMissing = Duration.ofDays(retryMissingDays);
        this.pool = pool;
    }

    /** 2 threads and at most 200 waiting; anything more is rejected rather than queued. */
    static ExecutorService newPool() {
        return new ThreadPoolExecutor(THREADS, THREADS, 0, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(QUEUE_SIZE),
                Thread.ofPlatform().name("charity-logo-", 0).daemon().factory());
    }

    @PreDestroy
    void stop() {
        pool.shutdownNow();
    }

    /**
     * The charity's last lookup result (FOUND, NONE or FAILED), or empty if none is stored yet. Starts a background
     * lookup if there's none yet or one is due.
     */
    public Optional<CharityLogo> logoFor(long registeredNumber) {
        Optional<CharityLogo> stored = repository.findById(registeredNumber);
        if (fetchEnabled && stored.map(this::isDue).orElse(true)) {
            startLookup(registeredNumber);
        }
        return stored;
    }

    private boolean isDue(CharityLogo logo) {
        Duration retryAfter = logo.getStatus() == Status.FOUND ? retryFound : retryMissing;
        return !clock.instant().isBefore(logo.getFetchedAt().plus(retryAfter));
    }

    private void startLookup(long registeredNumber) {
        if (!inFlight.add(registeredNumber)) {
            return;
        }
        try {
            pool.execute(() -> {
                try {
                    lookUp(registeredNumber);
                } finally {
                    inFlight.remove(registeredNumber);
                }
            });
        } catch (RejectedExecutionException e) {
            inFlight.remove(registeredNumber);
            log.debug("Logo lookup queue full; skipped charity {}", registeredNumber);
        }
    }

    private void lookUp(long registeredNumber) {
        try {
            CharityLogoFinder.Result result = finder.find(repository.findWebsite(registeredNumber).orElse(null));
            repository.save(new CharityLogo(registeredNumber, result.image(), result.contentType(), result.status(),
                    clock.instant()));
        } catch (RuntimeException e) {
            log.warn("Logo lookup for charity {} failed", registeredNumber, e);
        }
    }
}
