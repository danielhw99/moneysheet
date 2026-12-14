package com.danielhw99.budget.service;

import com.danielhw99.auth.security.ActiveAccount;
import com.danielhw99.budget.api.BudgetDtos.LivingBudgetDraft;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.danielhw99.budget.api.BudgetDtos;
import com.danielhw99.budget.api.BudgetDtos.DraftItem;
import com.danielhw99.budget.api.BudgetDtos.LivingBudget;
import com.danielhw99.budget.api.BudgetDtos.Preparation;
import com.danielhw99.budget.api.BudgetDtos.SetupInput;
import com.danielhw99.budget.api.BudgetDtos.Summary;
import com.danielhw99.budget.api.BudgetDtos.ItemSummary;
import com.danielhw99.budget.api.BudgetDtos.LivingBudgetSummary;
import com.danielhw99.budget.api.BudgetDtos.Item;
import com.danielhw99.budget.api.BudgetDtos.ItemInput;
import com.danielhw99.budget.entity.BudgetSetupStatus;
import com.danielhw99.budget.entity.FixedBudgetItem;
import com.danielhw99.budget.entity.MonthlyBudget;
import com.danielhw99.budget.repository.FixedBudgetItemRepository;
import com.danielhw99.budget.repository.MonthlyBudgetRepository;
import com.danielhw99.category.repository.CategoryRepository;
import com.danielhw99.category.entity.Category;
import com.danielhw99.category.entity.CategoryScope;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.api.ApiFormats;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.payment.repository.FixedPaymentRepository;
import com.danielhw99.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BudgetService {
    private final MonthlyBudgetRepository budgets;
    private final FixedBudgetItemRepository items;
    private final CategoryRepository categories;
    private final FixedPaymentRepository payments;
    private final UserRepository users;
    private final BudgetCalendar calendar;

    public BudgetService(MonthlyBudgetRepository budgets, FixedBudgetItemRepository items,
                         CategoryRepository categories, FixedPaymentRepository payments,
                         UserRepository users, BudgetCalendar calendar) {
        this.budgets = budgets;
        this.items = items;
        this.categories = categories;
        this.payments = payments;
        this.users = users;
        this.calendar = calendar;
    }

    @Transactional
    public Preparation prepare(Long userId, YearMonth month) {
        calendar.requireWritable(month);
        var owner = ActiveAccount.requireCurrent(users.findWithLockingById(userId).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED)));
        calendar.requireWritable(month);
        var existing = budgets.findByUser_IdAndMonthStart(userId, month.atDay(1));
        var previous = budgets.findByUser_IdAndMonthStart(userId, month.minusMonths(1).atDay(1));
        if (existing.isPresent()) return preparation(existing.get(), month, null);
        var budget = budgets.saveAndFlush(new MonthlyBudget(owner, month.atDay(1), BudgetSetupStatus.DRAFT,
                previous.map(MonthlyBudget::getLivingBudgetWeekday).orElse(null),
                previous.map(MonthlyBudget::getLivingBudgetSaturday).orElse(null),
                previous.map(MonthlyBudget::getLivingBudgetSunday).orElse(null)));
        previous.ifPresent(budget::copyLivingBudgetSettings);
        if (previous.isPresent()) {
            for (var item : items.findByMonthlyBudget_IdOrderByIdAsc(previous.get().getId())) {
                items.save(new FixedBudgetItem(budget, item.getCategory(), item.getName(), item.getAmount()));
            }
            items.flush();
        }
        return preparation(budget, month, previous.isPresent() ? ApiFormats.formatMonth(month.minusMonths(1)) : null);
    }

    private Preparation preparation(MonthlyBudget budget, YearMonth month, String source) {
        List<DraftItem> draftItems = new ArrayList<>();
        for (var item : items.findByMonthlyBudget_IdOrderByIdAsc(budget.getId())) {
            draftItems.add(new DraftItem(new ApiId(item.getId()), item.getName(),
                    categoryId(item), item.getAmount()));
        }
        return new Preparation(ApiFormats.formatMonth(month), budget.getSetupStatus() == BudgetSetupStatus.READY ? "ready" : "draft",
                source, draftItems, new LivingBudgetDraft(budget.getLivingBudgetPaymentMode(),budget.getLivingBudgetWeekday(), budget.getLivingBudgetSaturday(), budget.getLivingBudgetSunday()),
                budget.getLivingBudgetStartDate()!=null?budget.getLivingBudgetStartDate():firstBudget(budget.getUser().getId())?calendar.today():month.atDay(1),
                budget.getSetupStatus()==BudgetSetupStatus.DRAFT && firstBudget(budget.getUser().getId()));
    }


    @Transactional(readOnly = true)
    public Summary get(Long userId, YearMonth month) {
        MonthlyBudget budget = budgets.findByUser_IdAndMonthStart(userId, month.atDay(1))
                .orElseThrow(() -> new ApiException(ErrorCode.BUDGET_NOT_READY));
        requireReady(budget);
        return summary(budget, month);
    }

    @Transactional
    public Summary setup(Long userId, YearMonth month, SetupInput input) {
        calendar.requireWritable(month);
        ActiveAccount.requireCurrent(users.findWithLockingById(userId).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED)));
        calendar.requireWritable(month);
        MonthlyBudget budget = budgets.findByUser_IdAndMonthStart(userId, month.atDay(1))
                .orElseThrow(() -> new ApiException(ErrorCode.BUDGET_NOT_READY));
        if (budget.getSetupStatus() != BudgetSetupStatus.DRAFT) throw new ApiException(ErrorCode.CONFLICT);
        if (input == null || input.items() == null) throw new ApiException(ErrorCode.VALIDATION);
        var start=input.livingBudgetStartDate();
        if(start==null || !YearMonth.from(start).equals(month) || start.isAfter(calendar.today()) || (!firstBudget(userId) && !start.equals(month.atDay(1))))
            throw new ApiException(ErrorCode.VALIDATION,"livingBudgetStartDate","생활 예산 시작일을 확인해 주세요.");
        validateLivingBudget(input.livingBudget(),"livingBudget.");
        Map<Long, FixedBudgetItem> existing = items.findByMonthlyBudget_IdOrderByIdAsc(budget.getId())
                .stream().collect(Collectors.toMap(FixedBudgetItem::getId, Function.identity()));
        var seenIds = new HashSet<Long>();
        for (var item : input.items()) {
            if (item == null) throw new ApiException(ErrorCode.VALIDATION);
            validateItem(item.name(), item.categoryId(), item.amount());
            if (item.id() != null && !seenIds.add(item.id().value())) throw new ApiException(ErrorCode.VALIDATION);
            if (item.id() != null) {
                FixedBudgetItem current = existing.get(item.id().value());
                if (current == null) throw new ApiException(ErrorCode.NOT_FOUND);
            }
        }
        for (var current : existing.values()) {
            if (!seenIds.contains(current.getId())) {
                if (payments.existsByFixedBudgetItem_Id(current.getId())) throw new ApiException(ErrorCode.REFERENCED);
                items.delete(current);
            }
        }
        items.flush();
        for (var item : input.items()) {
            Category category = fixedCategory(userId, item.categoryId());
            if (item.id() == null) {
                items.save(new FixedBudgetItem(budget, category, item.name().strip(), item.amount()));
            } else {
                existing.get(item.id().value()).update(category, item.name().strip(), item.amount());
            }
        }
        applyLivingBudget(budget,input.livingBudget());
        budget.selectLivingBudgetStartDate(start);
        budget.finishSetup();
        items.flush();
        return summary(budget, month);
    }

    private Summary summary(MonthlyBudget budget, YearMonth month) {
        var result = new ArrayList<ItemSummary>();
        long fixedTotal = 0;
        Map<Long, Long> paidByItem = new java.util.HashMap<>();
        for (Object[] row : payments.sumAmountsByBudgetId(budget.getId())) {
            paidByItem.put((Long) row[0], ((Number) row[1]).longValue());
        }
        for (var item : items.findByMonthlyBudget_IdOrderByIdAsc(budget.getId())) {
            long paid = paidByItem.getOrDefault(item.getId(), 0L);
            if (paid > item.getAmount()) throw new ApiException(ErrorCode.AMOUNT_RANGE_EXCEEDED);
            fixedTotal = calendar.safeAdd(fixedTotal, item.getAmount());
            result.add(new ItemSummary(new ApiId(item.getId()), item.getName(),
                    categoryId(item), item.getAmount(), paid,
                    item.getAmount() - paid, paid == item.getAmount()));
        }
        LivingBudget livingBudget = new LivingBudget(budget.getLivingBudgetPaymentMode(),budget.getLivingBudgetWeekday(), budget.getLivingBudgetSaturday(), budget.getLivingBudgetSunday());
        var installments = calendar.livingBudgetInstallments(month, livingBudget.paymentMode(), livingBudget.weekday(), livingBudget.saturday(), livingBudget.sunday(),budget.getLivingBudgetStartDate());
        long total = calendar.safeAdd(calendar.safeAdd(installments.get(0), installments.get(1)), installments.get(2));
        return new Summary(ApiFormats.formatMonth(month), "ready", result, livingBudget,
                fixedTotal, new LivingBudgetSummary(total, installments),budget.getLivingBudgetStartDate());
    }

    private boolean firstBudget(Long userId) { return !budgets.existsByUser_IdAndSetupStatus(userId,BudgetSetupStatus.READY); }
    private void requireReady(MonthlyBudget budget) {
        if (budget.getSetupStatus() != BudgetSetupStatus.READY) throw new ApiException(ErrorCode.BUDGET_NOT_READY);
    }

    private void validateLivingBudget(LivingBudget livingBudget,String prefix) {
        if(livingBudget==null) throw new ApiException(ErrorCode.VALIDATION,prefix.isEmpty()?"livingBudget":prefix.substring(0,prefix.length()-1),"생활 예산 설정을 입력해 주세요.");
        if(livingBudget.paymentMode()==null) throw new ApiException(ErrorCode.VALIDATION,prefix+"paymentMode","지급 방식을 선택해 주세요.");
        if(!validAmount(livingBudget.weekday())) throw new ApiException(ErrorCode.VALIDATION,prefix+"weekday","주중 하루 예산을 1원 이상 입력해 주세요.");
        if(!validAmount(livingBudget.saturday())) throw new ApiException(ErrorCode.VALIDATION,prefix+"saturday","토요일 하루 예산을 1원 이상 입력해 주세요.");
        if(!validAmount(livingBudget.sunday())) throw new ApiException(ErrorCode.VALIDATION,prefix+"sunday","일요일 하루 예산을 1원 이상 입력해 주세요.");
    }
    private void applyLivingBudget(MonthlyBudget budget,LivingBudget livingBudget) {
        budget.configureLivingBudget(livingBudget.paymentMode(),livingBudget.weekday(),livingBudget.saturday(),livingBudget.sunday());
    }

    private void validateItem(String name, ApiId categoryId, Long amount) {
        if (!validAmount(amount) || name == null
                || name.strip().isEmpty() || name.strip().codePointCount(0, name.strip().length()) > 100)
            throw new ApiException(ErrorCode.VALIDATION);
    }

    private boolean validAmount(Long amount) { return amount != null && amount >= 1 && amount <= 9_999_999_999L; }

    private Category fixedCategory(Long userId, ApiId categoryId) {
        if (categoryId == null) return null;
        return categories.findById(categoryId.value())
                .filter(c -> c.getUser().getId().equals(userId) && c.getScope() == CategoryScope.FIXED_BUDGET)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }


    @Transactional
    public Summary updateLivingBudget(Long userId, YearMonth month, LivingBudget livingBudget) {
        MonthlyBudget budget = writableReady(userId, month);
        validateLivingBudget(livingBudget,"");
        applyLivingBudget(budget,livingBudget);
        return summary(budget, month);
    }

    @Transactional
    public Item createItem(Long userId, YearMonth month, ItemInput input) {
        MonthlyBudget budget = writableReady(userId, month);
        if (input == null) throw new ApiException(ErrorCode.VALIDATION);
        validateItem(input.name(), input.categoryId(), input.amount());
        Category category = fixedCategory(userId, input.categoryId());
        FixedBudgetItem saved = items.saveAndFlush(new FixedBudgetItem(budget, category, input.name().strip(), input.amount()));
        return itemResponse(saved);
    }

    @Transactional(readOnly = true)
    public Item getItem(Long userId, YearMonth month, Long id) {
        FixedBudgetItem item = items.findById(id)
                .filter(candidate -> candidate.getMonthlyBudget().getUser().getId().equals(userId)
                        && candidate.getMonthlyBudget().getMonthStart().equals(month.atDay(1)))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        requireReady(item.getMonthlyBudget());
        return itemResponse(item);
    }

    @Transactional
    public Item updateItem(Long userId, YearMonth month, Long id, ItemInput input) {
        FixedBudgetItem item = writableItem(userId, month, id);
        if (input == null) throw new ApiException(ErrorCode.VALIDATION);
        validateItem(input.name(), input.categoryId(), input.amount());
        if (input.amount() < payments.sumAmountByItemId(id)) throw new ApiException(ErrorCode.BUDGET_BELOW_PAID);
        item.update(fixedCategory(userId, input.categoryId()), input.name().strip(), input.amount());
        return itemResponse(item);
    }

    @Transactional
    public void deleteItem(Long userId, YearMonth month, Long id) {
        FixedBudgetItem item = writableItem(userId, month, id);
        if (payments.existsByFixedBudgetItem_Id(id)) throw new ApiException(ErrorCode.REFERENCED);
        items.delete(item);
    }

    private MonthlyBudget writableReady(Long userId, YearMonth month) {
        lockWritableMonth(userId, month);
        MonthlyBudget budget = budgets.findByUser_IdAndMonthStart(userId, month.atDay(1))
                .orElseThrow(() -> new ApiException(ErrorCode.BUDGET_NOT_READY));
        requireReady(budget);
        return budget;
    }

    private void lockWritableMonth(Long userId, YearMonth month) {
        calendar.requireWritable(month);
        ActiveAccount.requireCurrent(users.findWithLockingById(userId).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED)));
        calendar.requireWritable(month);
    }

    private FixedBudgetItem writableItem(Long userId, YearMonth month, Long id) {
        lockWritableMonth(userId, month);
        if (id == null || id < 1) throw new ApiException(ErrorCode.VALIDATION);
        FixedBudgetItem item = items.findById(id)
                .filter(candidate -> candidate.getMonthlyBudget().getUser().getId().equals(userId)
                        && candidate.getMonthlyBudget().getMonthStart().equals(month.atDay(1)))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        requireReady(item.getMonthlyBudget());
        return item;
    }

    private Item itemResponse(FixedBudgetItem item) {
        return new Item(new ApiId(item.getId()), item.getName(),
                categoryId(item), item.getAmount());
    }

    private ApiId categoryId(FixedBudgetItem item) {
        return item.getCategory() == null ? null : new ApiId(item.getCategory().getId());
    }
}
