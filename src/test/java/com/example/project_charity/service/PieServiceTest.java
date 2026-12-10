package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieSlice;
import com.example.project_charity.model.PieVisibility;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.PieCopyCount;
import com.example.project_charity.repository.PieRepository;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.data.domain.Limit;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PieServiceTest {

    @Mock
    private PieRepository pieRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CharityRepository charityRepository;
    @Mock
    private TransactionService transactionService;

    @InjectMocks
    private PieService pieService;

    private User alice;
    private Charity oxfam;
    private Charity shelter;

    @BeforeEach
    void setUp() {
        alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);
        oxfam = new Charity(null, "Oxfam", 0);
        oxfam.setId(10L);
        shelter = new Charity(null, "Shelter", 0);
        shelter.setId(20L);
    }

    // --- split ---

    @Test
    void splitDividesEvenlyWhenItCan() {
        assertThat(PieService.split(100, List.of(50, 30, 20))).containsExactly(50, 30, 20);
    }

    @Test
    void splitGivesLeftoverPointsToTheLargestSlice() {
        assertThat(PieService.split(10, List.of(33, 33, 34))).containsExactly(3, 3, 4);
    }

    @Test
    void splitCanLeaveSmallSlicesWithNothing() {
        assertThat(PieService.split(2, List.of(10, 10, 80))).containsExactly(0, 0, 2);
    }

    @Test
    void splitAlwaysAddsUpToTheAmount() {
        for (int amount = 1; amount <= 200; amount++) {
            int[] shares = PieService.split(amount, List.of(17, 33, 25, 25));
            assertThat(shares[0] + shares[1] + shares[2] + shares[3]).isEqualTo(amount);
        }
    }

    // --- createPie ---

    @Test
    void createPieSavesSlicesWithTheirCharities() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(charityRepository.findById(10L)).thenReturn(Optional.of(oxfam));
        when(charityRepository.findById(20L)).thenReturn(Optional.of(shelter));
        when(pieRepository.save(any(Pie.class))).thenAnswer(inv -> inv.getArgument(0));

        Pie pie = pieService.createPie(1L, "  Monthly  ", List.of(
                new PieSliceRequest(10L, 60), new PieSliceRequest(20L, 40)));

        assertThat(pie.getName()).isEqualTo("Monthly");
        assertThat(pie.getUser()).isEqualTo(alice);
        assertThat(pie.getSlices()).extracting(PieSlice::getCharity).containsExactly(oxfam, shelter);
        assertThat(pie.getSlices()).extracting(PieSlice::getPercentage).containsExactly(60, 40);
        assertThat(pie.getSlices()).allSatisfy(slice -> assertThat(slice.getPie()).isSameAs(pie));
    }

    @Test
    void createPieRejectsSlicesThatDontAddUpTo100() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));

        assertThatThrownBy(() -> pieService.createPie(1L, "Monthly", List.of(
                new PieSliceRequest(10L, 60), new PieSliceRequest(20L, 30))))
                .isInstanceOf(InvalidPieException.class)
                .hasMessage("Slices must add up to 100%, not 90%");
        verify(pieRepository, never()).save(any());
    }

    @Test
    void createPieRejectsTheSameCharityTwice() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));

        assertThatThrownBy(() -> pieService.createPie(1L, "Monthly", List.of(
                new PieSliceRequest(10L, 50), new PieSliceRequest(10L, 50))))
                .isInstanceOf(InvalidPieException.class)
                .hasMessage("Each charity can only appear once in a pie");
    }

    @Test
    void createPieRejectsAPercentageOutOfRange() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));

        assertThatThrownBy(() -> pieService.createPie(1L, "Monthly", List.of(
                new PieSliceRequest(10L, 0), new PieSliceRequest(20L, 100))))
                .isInstanceOf(InvalidPieException.class)
                .hasMessage("Each slice must be between 1% and 100%");
    }

    @Test
    void createPieRejectsAnEmptyPie() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));

        assertThatThrownBy(() -> pieService.createPie(1L, "Monthly", List.of()))
                .isInstanceOf(InvalidPieException.class)
                .hasMessage("A pie needs at least one charity");
    }

    @Test
    void createPieRejectsMoreThanEightCharities() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        List<PieSliceRequest> nineSlices = List.of(
                new PieSliceRequest(1L, 10), new PieSliceRequest(2L, 10), new PieSliceRequest(3L, 10),
                new PieSliceRequest(4L, 10), new PieSliceRequest(5L, 10), new PieSliceRequest(6L, 10),
                new PieSliceRequest(7L, 10), new PieSliceRequest(8L, 10), new PieSliceRequest(9L, 20));

        assertThatThrownBy(() -> pieService.createPie(1L, "Monthly", nineSlices))
                .isInstanceOf(InvalidPieException.class)
                .hasMessage("A pie can have at most 8 charities");
        verify(pieRepository, never()).save(any());
    }

    @Test
    void createPieRejectsABlankName() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));

        assertThatThrownBy(() -> pieService.createPie(1L, "   ", List.of(new PieSliceRequest(10L, 100))))
                .isInstanceOf(InvalidPieException.class)
                .hasMessage("Give your pie a name");
    }

    @Test
    void createPieRejectsANameTheUserAlreadyUses() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(pieRepository.existsByUserIdAndName(1L, "Monthly")).thenReturn(true);

        assertThatThrownBy(() -> pieService.createPie(1L, "Monthly", List.of(new PieSliceRequest(10L, 100))))
                .isInstanceOf(DuplicatePieNameException.class);
        verify(pieRepository, never()).save(any());
    }

    @Test
    void createPieRejectsACharityThatDoesntExist() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(charityRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> pieService.createPie(1L, "Monthly", List.of(new PieSliceRequest(99L, 100))))
                .isInstanceOf(CharityNotFoundException.class);
        verify(pieRepository, never()).save(any());
    }

    // --- get / update / delete ---

    @Test
    void someoneElsesPieIsNotFound() {
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> pieService.getPie(1L, 5L)).isInstanceOf(PieNotFoundException.class);
        assertThatThrownBy(() -> pieService.deletePie(1L, 5L)).isInstanceOf(PieNotFoundException.class);
        verify(pieRepository, never()).delete(any());
    }

    @Test
    void updatePieReplacesNameAndSlices() {
        Pie pie = pieWith(slice(oxfam, 100));
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(pie));
        when(charityRepository.findById(20L)).thenReturn(Optional.of(shelter));

        pieService.updatePie(1L, 5L, "Renamed", List.of(new PieSliceRequest(20L, 100)));

        assertThat(pie.getName()).isEqualTo("Renamed");
        assertThat(pie.getSlices()).extracting(PieSlice::getCharity).containsExactly(shelter);
        verify(pieRepository).flush();
    }

    @Test
    void updatePieRejectsANameUsedByAnotherOfTheUsersPies() {
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(pieWith(slice(oxfam, 100))));
        when(pieRepository.existsByUserIdAndNameAndIdNot(1L, "Taken", 5L)).thenReturn(true);

        assertThatThrownBy(() -> pieService.updatePie(1L, 5L, "Taken", List.of(new PieSliceRequest(10L, 100))))
                .isInstanceOf(DuplicatePieNameException.class);
    }

    // --- donateViaPie ---

    @Test
    void donateViaPieDonatesEachSlicesShare() {
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(pieWith(slice(oxfam, 60), slice(shelter, 40))));
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        Transaction toOxfam = new Transaction(alice, oxfam, 60);
        Transaction toShelter = new Transaction(alice, shelter, 40);
        when(transactionService.donate(1L, 10L, 60)).thenReturn(toOxfam);
        when(transactionService.donate(1L, 20L, 40)).thenReturn(toShelter);

        List<Transaction> result = pieService.donateViaPie(1L, 5L, 100);

        assertThat(result).containsExactly(toOxfam, toShelter);
    }

    @Test
    void donateViaPieSkipsSlicesThatWouldGetNothing() {
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(pieWith(slice(oxfam, 10), slice(shelter, 90))));
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(transactionService.donate(1L, 20L, 5)).thenReturn(new Transaction(alice, shelter, 5));

        List<Transaction> result = pieService.donateViaPie(1L, 5L, 5);

        assertThat(result).hasSize(1);
        verify(transactionService, never()).donate(1L, 10L, 0);
    }

    @Test
    void donateViaPieRefusesWhenTheUserHasTooFewPoints() {
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(pieWith(slice(oxfam, 100))));
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));

        assertThatThrownBy(() -> pieService.donateViaPie(1L, 5L, 1001))
                .isInstanceOf(InsufficientPointsException.class);
        verify(transactionService, never()).donate(anyLong(), anyLong(), anyInt());
    }

    @Test
    void donateViaPieRefusesAPieThatNoLongerAddsUpTo100() {
        // e.g. a 30% charity deleted its account and its slice went with it
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(pieWith(slice(oxfam, 70))));

        assertThatThrownBy(() -> pieService.donateViaPie(1L, 5L, 100))
                .isInstanceOf(InvalidPieException.class)
                .hasMessageContaining("needs updating");
        verify(transactionService, never()).donate(anyLong(), anyLong(), anyInt());
    }

    @Test
    void donateViaPieRejectsANonPositiveAmount() {
        assertThatThrownBy(() -> pieService.donateViaPie(1L, 5L, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be positive");
    }

    // --- sharing ---

    @Test
    void newPiesArePrivateUnlessSharedAndSharingRecordsWhen() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(charityRepository.findById(10L)).thenReturn(Optional.of(oxfam));
        when(pieRepository.save(any(Pie.class))).thenAnswer(inv -> inv.getArgument(0));

        Pie privatePie = pieService.createPie(1L, "Private", List.of(new PieSliceRequest(10L, 100)));
        Pie publicPie = pieService.createPie(1L, "Public", List.of(new PieSliceRequest(10L, 100)),
                PieVisibility.PUBLIC, null);

        assertThat(privatePie.getVisibility()).isEqualTo(PieVisibility.PRIVATE);
        assertThat(privatePie.getSharedAt()).isNull();
        assertThat(publicPie.getVisibility()).isEqualTo(PieVisibility.PUBLIC);
        assertThat(publicPie.getSharedAt()).isNotNull();
    }

    @Test
    void updatePieKeepsVisibilityWhenNoneIsGiven() {
        Pie pie = pieWith(slice(oxfam, 100));
        pie.setVisibility(PieVisibility.PUBLIC);
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(pie));
        when(charityRepository.findById(10L)).thenReturn(Optional.of(oxfam));

        pieService.updatePie(1L, 5L, "Monthly", List.of(new PieSliceRequest(10L, 100)));

        assertThat(pie.getVisibility()).isEqualTo(PieVisibility.PUBLIC);
    }

    @Test
    void makingAPiePrivateAgainKeepsWhenItWasShared() {
        Pie pie = pieWith(slice(oxfam, 100));
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(pie));
        when(charityRepository.findById(10L)).thenReturn(Optional.of(oxfam));

        pieService.updatePie(1L, 5L, "Monthly", List.of(new PieSliceRequest(10L, 100)), PieVisibility.PUBLIC);
        var firstShared = pie.getSharedAt();
        pieService.updatePie(1L, 5L, "Monthly", List.of(new PieSliceRequest(10L, 100)), PieVisibility.PUBLIC);

        assertThat(pie.getSharedAt()).isEqualTo(firstShared); // already public: not re-dated
        pieService.updatePie(1L, 5L, "Monthly", List.of(new PieSliceRequest(10L, 100)), PieVisibility.PRIVATE);
        assertThat(pie.getVisibility()).isEqualTo(PieVisibility.PRIVATE);
    }

    @Test
    void copyingAPublicPieRecordsWhereItCameFrom() {
        User bob = new User(2L, "auth0|bob", "bob", "bob@example.com", 500);
        Pie original = pieWith(slice(oxfam, 100));
        original.setId(7L);
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));
        when(pieRepository.findByIdAndVisibility(7L, PieVisibility.PUBLIC)).thenReturn(Optional.of(original));
        when(charityRepository.findById(10L)).thenReturn(Optional.of(oxfam));
        when(pieRepository.save(any(Pie.class))).thenAnswer(inv -> inv.getArgument(0));

        Pie copy = pieService.createPie(2L, "Alice's Monthly", List.of(new PieSliceRequest(10L, 100)),
                PieVisibility.PRIVATE, 7L);

        assertThat(copy.getUser()).isEqualTo(bob);
        assertThat(copy.getCopiedFromPieId()).isEqualTo(7L);
        assertThat(copy.getVisibility()).isEqualTo(PieVisibility.PRIVATE);
    }

    @Test
    void copyingAPrivateOrMissingPieIsNotFound() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(pieRepository.findByIdAndVisibility(7L, PieVisibility.PUBLIC)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> pieService.createPie(1L, "Copy", List.of(new PieSliceRequest(10L, 100)),
                PieVisibility.PRIVATE, 7L))
                .isInstanceOf(PieNotFoundException.class);
        verify(pieRepository, never()).save(any());
    }

    @Test
    void copyingYourOwnPieIsRejected() {
        Pie mine = pieWith(slice(oxfam, 100));
        mine.setId(7L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(pieRepository.findByIdAndVisibility(7L, PieVisibility.PUBLIC)).thenReturn(Optional.of(mine));

        assertThatThrownBy(() -> pieService.createPie(1L, "Copy", List.of(new PieSliceRequest(10L, 100)),
                PieVisibility.PRIVATE, 7L))
                .isInstanceOf(InvalidPieException.class)
                .hasMessage("This pie is already yours");
        verify(pieRepository, never()).save(any());
    }

    @Test
    void getPublicPieHidesPrivatePies() {
        when(pieRepository.findByIdAndVisibility(5L, PieVisibility.PUBLIC)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> pieService.getPublicPie(5L)).isInstanceOf(PieNotFoundException.class);
    }

    @Test
    void copyCountsIncludeZeroForPiesNeverCopied() {
        when(pieRepository.countCopies(List.of(5L, 6L))).thenReturn(List.of(new PieCopyCount(5L, 3L)));

        assertThat(pieService.copyCounts(List.of(5L, 6L))).containsOnly(Map.entry(5L, 3L), Map.entry(6L, 0L));
        assertThat(pieService.copyCounts(List.of())).isEmpty();
    }

    @Test
    void publicPiesUsesTheRequestedOrder() {
        pieService.publicPies(PublicPieSort.POPULAR, 10);
        pieService.publicPies(PublicPieSort.NEW, 5);

        verify(pieRepository).findPublicMostCopied(Limit.of(10));
        verify(pieRepository).findPublicNewest(Limit.of(5));
    }

    private Pie pieWith(PieSlice... slices) {
        Pie pie = new Pie();
        pie.setId(5L);
        pie.setUser(alice);
        pie.setName("Monthly");
        for (PieSlice slice : slices) {
            slice.setPie(pie);
            pie.getSlices().add(slice);
        }
        return pie;
    }

    private PieSlice slice(Charity charity, int percentage) {
        return new PieSlice(null, charity, percentage);
    }
}
