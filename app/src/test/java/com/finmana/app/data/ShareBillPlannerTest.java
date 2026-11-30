package com.finmana.app.data;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ShareBillPlannerTest {
    @Test
    public void equalSplitPutsMeFirstAndDistributesEveryDongToFirstPeople() {
        List<ShareBillPlanner.Participant> result = ShareBillPlanner.equalSplit(
            100, Arrays.asList("An", "Bình"));

        assertEquals(3, result.size());
        assertTrue(result.get(0).me);
        assertEquals("Tôi", result.get(0).name);
        assertParticipants(result, 34, 33, 33);
        assertEquals(100, sum(result));
    }

    @Test
    public void equalSplitWorksWithoutMeAndMeCanBeRemovedBeforeRecalculation() {
        List<ShareBillPlanner.Participant> friendsOnly = ShareBillPlanner.equalSplit(
            10, Arrays.asList("An", "Bình", "Chi"), false);
        assertFalse(friendsOnly.get(0).me);
        assertParticipants(friendsOnly, 4, 3, 3);

        List<ShareBillPlanner.Participant> editable = new ArrayList<>(
            ShareBillPlanner.equalSplit(100, Collections.singletonList("An")));
        editable.remove(0);
        editable.add(new ShareBillPlanner.Participant(null, "Bình", 0, false));
        assertParticipants(ShareBillPlanner.assignEqualAmounts(101, editable), 51, 50);
        assertParticipants(editable, 50, 0);
    }

    @Test
    public void equalSplitPreservesProvidedIdsAndDisplayNamesWhenRecalculated() {
        ShareBillPlanner.Participant me = participant("me-id", "Mình", 1, true);
        ShareBillPlanner.Participant friend = participant("friend-id", "Nguyễn Văn An", 2, false);
        List<ShareBillPlanner.Participant> result = ShareBillPlanner.assignEqualAmounts(
            101, Arrays.asList(me, friend));

        assertEquals("me-id", result.get(0).syncId);
        assertEquals("Mình", result.get(0).name);
        assertTrue(result.get(0).me);
        assertEquals("friend-id", result.get(1).syncId);
        assertEquals("Nguyễn Văn An", result.get(1).name);
        assertParticipants(result, 51, 50);
    }

    @Test
    public void participantNamesAreTrimmedAndDeduplicatedAccentAndCaseInsensitively() {
        List<ShareBillPlanner.Participant> result = ShareBillPlanner.participantsFromNames(
            Arrays.asList("  An  ", "an", "Àn", "Bình", "  BÌNH ", "Toi", " "), true);

        assertEquals(3, result.size());
        assertEquals("Tôi", result.get(0).name);
        assertEquals("An", result.get(1).name);
        assertEquals("Bình", result.get(2).name);
    }

    @Test
    public void customValidationRequiresTwoPeoplePositiveAmountsAndExactSum() {
        List<ShareBillPlanner.Participant> valid = plan(40, 60);
        assertTrue(ShareBillPlanner.validateCustom(100, valid).isEmpty());
        assertEquals(EnumSet.of(ShareBillPlanner.ValidationError.UNDER_ALLOCATED),
            ShareBillPlanner.validateCustom(100, plan(39, 60)));
        assertEquals(EnumSet.of(ShareBillPlanner.ValidationError.OVER_ALLOCATED),
            ShareBillPlanner.validateCustom(100, plan(41, 60)));
        assertEquals(EnumSet.of(ShareBillPlanner.ValidationError.TOO_FEW_PARTICIPANTS),
            ShareBillPlanner.validateCustom(100,
                Collections.singletonList(participant(null, "An", 100, false))));
        assertTrue(ShareBillPlanner.validateCustom(100, plan(0, 100))
            .contains(ShareBillPlanner.ValidationError.NON_POSITIVE_AMOUNT));
        assertTrue(ShareBillPlanner.validateCustom(0, plan(0, 0))
            .contains(ShareBillPlanner.ValidationError.NON_POSITIVE_TOTAL));
    }

    @Test
    public void customValidationRequiresEveryFriendToBeNamedButAllowsBlankMeName() {
        List<ShareBillPlanner.Participant> participants = Arrays.asList(
            participant(null, "", 50, true), participant(null, "  ", 50, false));
        Set<ShareBillPlanner.ValidationError> errors = ShareBillPlanner.validateCustom(
            100, participants);
        assertEquals(EnumSet.of(ShareBillPlanner.ValidationError.FRIEND_NAME_REQUIRED), errors);

        participants.get(1).name = "An";
        assertTrue(ShareBillPlanner.validateCustom(100, participants).isEmpty());
        assertEquals(EnumSet.of(ShareBillPlanner.ValidationError.MULTIPLE_ME),
            ShareBillPlanner.validateCustom(100, Arrays.asList(
                participant(null, "Tôi", 50, true), participant(null, "Tôi", 50, true))));
    }

    @Test
    public void buildDraftsPreservesIdsAndOnlyFriendsBecomeFullAmountAdvances() {
        List<ShareBillPlanner.Participant> participants = Arrays.asList(
            participant("old-me", "Tôi", 34, true),
            participant("old-an", "  Nguyễn Văn An  ", 33, false),
            participant(null, "Bình", 33, false));

        List<SplitDraft> drafts = ShareBillPlanner.buildDrafts(100, participants,
            "Ăn uống", "Bữa tối");

        assertEquals(3, drafts.size());
        assertDraft(drafts.get(0), "old-me", 34, false, 0, "");
        assertDraft(drafts.get(1), "old-an", 33, true, 33, "Nguyễn Văn An");
        assertDraft(drafts.get(2), null, 33, true, 33, "Bình");
        for (SplitDraft draft : drafts) {
            assertEquals("Ăn uống", draft.category);
            assertEquals("Bữa tối", draft.note);
            assertEquals("", draft.reimbursementFor);
            assertFalse(draft.auto);
        }
    }

    @Test
    public void buildDraftsWithoutMeStillMarksEveryFriendAsAdvance() {
        List<SplitDraft> drafts = ShareBillPlanner.buildDrafts(
            ShareBillPlanner.equalSplit(100, Arrays.asList("An", "Bình"), false),
            "Ăn uống", "");
        assertEquals(2, drafts.size());
        assertTrue(drafts.get(0).advance);
        assertTrue(drafts.get(1).advance);
        assertEquals(50, drafts.get(0).advancedAmount);
        assertEquals(50, drafts.get(1).advancedAmount);
    }

    @Test
    public void buildDraftsRejectsUnderOverAndInvalidParticipants() {
        assertBuildFails(100, plan(40, 50));
        assertBuildFails(100, plan(50, 60));
        assertBuildFails(100, plan(0, 100));
        assertBuildFails(100, Collections.singletonList(
            participant(null, "An", 100, false)));
    }

    @Test
    public void protectedRepaymentRemovalBlocksOnlyOldPartsWithActiveLinks() {
        MoneyTransaction protectedPart = part("protected");
        MoneyTransaction unlinked = part("unlinked");
        MoneyTransaction deletedLink = part("deleted-link");
        MoneyTransaction repayment = repayment("protected", false);
        MoneyTransaction deletedRepayment = repayment("deleted-link", true);

        List<ShareBillPlanner.Participant> onlyUnlinkedRetained = Collections.singletonList(
            participant("unlinked", "Bình", 100, false));
        List<MoneyTransaction> old = Arrays.asList(protectedPart, unlinked, deletedLink);
        List<MoneyTransaction> all = Arrays.asList(protectedPart, unlinked, deletedLink,
            repayment, deletedRepayment);

        assertEquals(Collections.singletonList("protected"),
            ShareBillPlanner.protectedRepaymentRemovals(old, all, onlyUnlinkedRetained));
        assertFalse(ShareBillPlanner.canRemoveParticipants(old, all, onlyUnlinkedRetained));
        assertTrue(ShareBillPlanner.validateParticipantUpdate(100, old, all,
            onlyUnlinkedRetained).contains(
                ShareBillPlanner.ValidationError.LINKED_REPAYMENT_REMOVAL));
    }

    @Test
    public void retainedSyncIdMayBeRenamedAndUnlinkedPartMayBeRemoved() {
        MoneyTransaction oldPart = part("part-1");
        MoneyTransaction repayment = repayment("part-1", false);
        List<ShareBillPlanner.Participant> renamed = Arrays.asList(
            participant("part-1", "Tên mới", 60, false),
            participant(null, "Người mới", 40, false));
        assertTrue(ShareBillPlanner.canRemoveParticipants(
            Collections.singletonList(oldPart), Arrays.asList(oldPart, repayment), renamed));

        assertTrue(ShareBillPlanner.canRemoveParticipants(
            Collections.singletonList(part("unlinked")), Collections.emptyList(),
            Collections.emptyList()));
    }

    private static List<ShareBillPlanner.Participant> plan(long meAmount, long friendAmount) {
        return Arrays.asList(participant(null, "Tôi", meAmount, true),
            participant(null, "An", friendAmount, false));
    }

    private static ShareBillPlanner.Participant participant(String id, String name,
                                                             long amount, boolean me) {
        return new ShareBillPlanner.Participant(id, name, amount, me);
    }

    private static MoneyTransaction part(String id) {
        MoneyTransaction result = new MoneyTransaction();
        result.syncId = id;
        result.parentSyncId = "parent";
        result.type = TransactionType.EXPENSE;
        return result;
    }

    private static MoneyTransaction repayment(String target, boolean deleted) {
        MoneyTransaction result = new MoneyTransaction();
        result.type = TransactionType.INCOME;
        result.amount = 20;
        result.reimbursementForSyncId = target;
        result.deleted = deleted;
        return result;
    }

    private static long sum(List<ShareBillPlanner.Participant> participants) {
        long total = 0;
        for (ShareBillPlanner.Participant participant : participants) total += participant.amount;
        return total;
    }

    private static void assertParticipants(List<ShareBillPlanner.Participant> participants,
                                           long... amounts) {
        assertEquals(amounts.length, participants.size());
        for (int i = 0; i < amounts.length; i++) {
            assertEquals(amounts[i], participants.get(i).amount);
        }
    }

    private static void assertDraft(SplitDraft draft, String id, long amount, boolean advance,
                                    long advancedAmount, String party) {
        assertEquals(id, draft.syncId);
        assertEquals(amount, draft.amount);
        assertEquals(advance, draft.advance);
        assertEquals(advancedAmount, draft.advancedAmount);
        assertEquals(party, draft.debtParty);
    }

    private static void assertBuildFails(long total,
                                         List<ShareBillPlanner.Participant> participants) {
        try {
            ShareBillPlanner.buildDrafts(total, participants, "", "");
            fail("Expected invalid plan to be rejected");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }
}
