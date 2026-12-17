package com.intrestflow.repo;

import com.intrestflow.domain.*;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public final class Repos {
    private Repos() {}

    public interface CustomerRepo extends JpaRepository<Customer, Long> {}

    public interface LoanRepo extends JpaRepository<Loan, Long> {
        @Query("select l from Loan l join fetch l.customer where l.disbursedOn <= :to")
        List<Loan> disbursedUpTo(@Param("to") LocalDate to);
        List<Loan> findByStatus(Enums.LoanStatus status);
    }

    public interface AccrualRepo extends JpaRepository<InterestAccrual, Long> {
        @Query("select a from InterestAccrual a join fetch a.loan where a.accrualDate <= :to")
        List<InterestAccrual> upTo(@Param("to") LocalDate to);
        boolean existsByLoanIdAndAccrualDate(Long loanId, LocalDate date);
        boolean existsByAccrualDate(LocalDate date);
    }

    public interface PaymentRepo extends JpaRepository<Payment, Long> {
        /** Confirmed payments only, dated by confirmation. */
        @Query("select p from Payment p join fetch p.loan l join fetch l.customer " +
               "where p.status = com.intrestflow.domain.Enums$PaymentStatus.CONFIRMED and p.confirmedOn <= :to")
        List<Payment> confirmedUpTo(@Param("to") LocalDate to);

        @Query("select p from Payment p join fetch p.loan l join fetch l.customer order by p.createdAt desc")
        List<Payment> recent(Pageable page);

        @Query("select p from Payment p join fetch p.loan l join fetch l.customer")
        List<Payment> allWithLoan();
    }

    public interface ExpenseRepo extends JpaRepository<Expense, Long> {
        List<Expense> findBySpentOnLessThanEqual(LocalDate to);
    }
}
