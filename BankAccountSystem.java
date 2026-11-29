import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * A menu-driven, single-file banking application for learning and portfolio use.
 * Account records are stored in the current user's home directory, outside the project.
 * This program is an educational simulation, not software for handling real money.
 */
public class BankAccountSystem {
    private static final Scanner INPUT = new Scanner(System.in);
    private static final java.text.NumberFormat CURRENCY =
            java.text.NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN"));
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
    private static final Path DATA_FILE = Paths.get(
            System.getProperty("user.home"), ".java-bank", "bank-data.ser");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int PIN_ITERATIONS = 120_000;
    private static final int PIN_LENGTH = 6;

    public static void main(String[] args) {
        Bank bank;
        try {
            bank = Bank.load(DATA_FILE);
        } catch (IOException | ClassNotFoundException exception) {
            System.out.println("Could not load the bank data: " + exception.getMessage());
            System.out.println("The app stopped to protect the existing data file.");
            return;
        }

        Account signedInAccount = null;
        System.out.println("========================================");
        System.out.println("          JAVA COMMUNITY BANK");
        System.out.println("========================================");

        boolean running = true;
        while (running) {
            if (signedInAccount == null) {
                showWelcomeMenu();
                int choice = readInt("Choose an option: ");
                switch (choice) {
                    case 1:
                        signedInAccount = openAccount(bank);
                        break;
                    case 2:
                        signedInAccount = signIn(bank);
                        break;
                    case 3:
                        running = false;
                        System.out.println("Thank you for using Java Community Bank.");
                        break;
                    default:
                        System.out.println("Please choose 1, 2, or 3.");
                }
            } else {
                showAccountMenu(signedInAccount);
                int choice = readInt("Choose an option: ");
                switch (choice) {
                    case 1:
                        showAccountDetails(signedInAccount);
                        break;
                    case 2:
                        deposit(signedInAccount, bank);
                        break;
                    case 3:
                        withdraw(signedInAccount, bank);
                        break;
                    case 4:
                        transfer(signedInAccount, bank);
                        break;
                    case 5:
                        viewTransactionHistory(signedInAccount);
                        break;
                    case 6:
                        processMonthlyInterest(signedInAccount, bank);
                        break;
                    case 7:
                        signedInAccount = null;
                        System.out.println("You have been signed out.");
                        break;
                    case 8:
                        running = false;
                        System.out.println("Thank you for using Java Community Bank.");
                        break;
                    default:
                        System.out.println("Please choose a number from 1 to 8.");
                }
            }
            System.out.println();
        }
        INPUT.close();
    }

    private static void showWelcomeMenu() {
        System.out.println("--------------- BANK ------------------");
        System.out.println("1. Open an account");
        System.out.println("2. Sign in");
        System.out.println("3. Exit");
        System.out.println("----------------------------------------");
    }

    private static void showAccountMenu(Account account) {
        System.out.println("\nSigned in: " + account.getHolderName() + " | A/C " + account.getAccountNumber());
        System.out.println("--------------- MENU ------------------");
        System.out.println("1. Account overview");
        System.out.println("2. Deposit money");
        System.out.println("3. Withdraw money");
        System.out.println("4. Transfer to another account");
        System.out.println("5. View account statement");
        System.out.println("6. Process this month's interest / overdraft charge");
        System.out.println("7. Sign out");
        System.out.println("8. Exit");
        System.out.println("----------------------------------------");
    }

    private static Account openAccount(Bank bank) {
        String name = readNonEmpty("Full name: ");
        String type;
        while (true) {
            type = readNonEmpty("Account type (Savings/Current): ");
            if (type.equalsIgnoreCase("Savings") || type.equalsIgnoreCase("Current")) {
                type = type.substring(0, 1).toUpperCase(Locale.ROOT)
                        + type.substring(1).toLowerCase(Locale.ROOT);
                break;
            }
            System.out.println("Enter Savings or Current.");
        }

        String pin = readNewPin();
        Account account = bank.createAccount(name, type, pin);
        saveBank(bank);
        System.out.println("Account opened successfully.");
        System.out.println("Account number: " + account.getAccountNumber());
        System.out.println("Account type: " + account.getAccountType());
        System.out.println("Opening balance: " + formatMoney(account.getBalance()));
        printAccountTerms(account);
        System.out.println("You are now signed in. Keep your account number and PIN private.");
        return account;
    }

    private static Account signIn(Bank bank) {
        String accountNumber = readNonEmpty("Account number: ");
        Account account = bank.findAccount(accountNumber);
        if (account == null) {
            System.out.println("Sign-in failed. Check the account number and PIN.");
            return null;
        }

        for (int attempt = 1; attempt <= 3; attempt++) {
            String pin = readNonEmpty("6-digit PIN: ");
            if (account.verifyPin(pin)) {
                System.out.println("Welcome back, " + account.getHolderName() + ".");
                return account;
            }
            int remaining = 3 - attempt;
            if (remaining > 0) System.out.println("Incorrect PIN. Attempts remaining: " + remaining);
        }
        System.out.println("Sign-in failed. Start again to retry.");
        return null;
    }

    private static void showAccountDetails(Account account) {
        System.out.println("\nACCOUNT OVERVIEW");
        System.out.println("Account number : " + account.getAccountNumber());
        System.out.println("Account holder : " + account.getHolderName());
        System.out.println("Account type   : " + account.getAccountType());
        System.out.println("Available balance: " + formatMoney(account.getBalance()));
        printAccountTerms(account);
        if (account.getAccountType().equals("Current")) {
            System.out.println("Available overdraft: " + formatMoney(account.getAvailableOverdraft()));
        }
        System.out.println("Transactions   : " + account.getTransactions().size());
    }

    private static void printAccountTerms(Account account) {
        if (account.getAccountType().equals("Savings")) {
            System.out.println("Savings interest rate: " + formatRate(Account.SAVINGS_ANNUAL_RATE)
                    + " (calculated monthly on the balance)");
        } else {
            System.out.println("Overdraft limit: " + formatMoney(account.getOverdraftLimit()));
            System.out.println("Overdraft charge rate: " + formatRate(Account.CURRENT_OVERDRAFT_ANNUAL_RATE)
                    + " (charged monthly when overdrawn)");
        }
    }

    private static void deposit(Account account, Bank bank) {
        BigDecimal amount = readAmount("Amount to deposit: ");
        account.deposit(amount);
        saveBank(bank);
        System.out.println("Deposit successful. New balance: " + formatMoney(account.getBalance()));
    }

    private static void withdraw(Account account, Bank bank) {
        BigDecimal amount = readAmount("Amount to withdraw: ");
        if (!account.withdraw(amount)) {
            System.out.println("Withdrawal declined. It would exceed the available balance or overdraft limit.");
            System.out.println("Current balance: " + formatMoney(account.getBalance()));
            return;
        }
        saveBank(bank);
        System.out.println("Withdrawal successful. New balance: " + formatMoney(account.getBalance()));
    }

    private static void transfer(Account sender, Bank bank) {
        String recipientNumber = readNonEmpty("Recipient account number: ");
        Account recipient = bank.findAccount(recipientNumber);
        if (recipient == null) {
            System.out.println("Recipient account was not found. No money was transferred.");
            return;
        }
        if (sender == recipient) {
            System.out.println("You cannot transfer money to the same account.");
            return;
        }

        System.out.println("Recipient: " + recipient.getHolderName() + " | A/C " + recipient.getAccountNumber());
        BigDecimal amount = readAmount("Amount to transfer: ");
        if (!sender.canWithdraw(amount)) {
            System.out.println("Transfer declined. It would exceed your available balance or overdraft limit.");
            return;
        }

        bank.transfer(sender, recipient, amount);
        saveBank(bank);
        System.out.println("Transfer successful.");
        System.out.println("Your new balance: " + formatMoney(sender.getBalance()));
    }

    private static void viewTransactionHistory(Account account) {
        List<Transaction> transactions = account.getTransactions();
        if (transactions.isEmpty()) {
            System.out.println("No transactions have been recorded for this account.");
            return;
        }

        System.out.println("\nACCOUNT STATEMENT | A/C " + account.getAccountNumber());
        System.out.printf("%-22s %-34s %15s %15s%n", "Date and time", "Description", "Amount", "Balance");
        System.out.println("------------------------------------------------------------------------------------------");
        for (Transaction transaction : transactions) {
            System.out.printf("%-22s %-34s %15s %15s%n",
                    transaction.getDateTime().format(DATE_FORMAT),
                    shorten(transaction.getDescription(), 32),
                    formatMoney(transaction.getAmount()),
                    formatMoney(transaction.getBalanceAfter()));
        }
    }

    private static void processMonthlyInterest(Account account, Bank bank) {
        BigDecimal amount = account.processMonthlyInterest(YearMonth.now());
        if (amount == null) {
            System.out.println("This account has already been processed for " + YearMonth.now() + ".");
            return;
        }
        saveBank(bank);
        if (amount.signum() > 0) {
            System.out.println("Monthly interest credited: " + formatMoney(amount));
        } else if (amount.signum() < 0) {
            System.out.println("Monthly overdraft charge: " + formatMoney(amount.abs()));
        } else {
            System.out.println("No interest or overdraft charge applies this month.");
        }
        System.out.println("New balance: " + formatMoney(account.getBalance()));
    }

    private static String readNewPin() {
        while (true) {
            String pin = readNonEmpty("Create a 6-digit PIN: ");
            if (!pin.matches("\\d{" + PIN_LENGTH + "}")) {
                System.out.println("PIN must contain exactly 6 digits.");
                continue;
            }
            String confirmation = readNonEmpty("Re-enter PIN: ");
            if (!pin.equals(confirmation)) {
                System.out.println("PINs did not match. Try again.");
                continue;
            }
            return pin;
        }
    }

    private static int readInt(String prompt) {
        while (true) {
            System.out.print(prompt);
            String value = INPUT.nextLine().trim();
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException exception) {
                System.out.println("Enter a whole number.");
            }
        }
    }

    private static BigDecimal readAmount(String prompt) {
        while (true) {
            System.out.print(prompt);
            String value = INPUT.nextLine().trim();
            try {
                BigDecimal amount = new BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY);
                if (amount.compareTo(BigDecimal.ZERO) > 0) return amount;
                System.out.println("Amount must be greater than zero.");
            } catch (NumberFormatException | ArithmeticException exception) {
                System.out.println("Enter a valid amount with up to two decimal places (for example, 1250.50).");
            }
        }
    }

    private static String readNonEmpty(String prompt) {
        while (true) {
            System.out.print(prompt);
            String value = INPUT.nextLine().trim();
            if (!value.isEmpty()) return value;
            System.out.println("This field cannot be empty.");
        }
    }

    private static String formatMoney(BigDecimal amount) {
        return CURRENCY.format(amount);
    }

    private static String formatRate(BigDecimal rate) {
        return rate.multiply(new BigDecimal("100")).stripTrailingZeros().toPlainString() + "% per year";
    }

    private static String shorten(String value, int maxLength) {
        if (value.length() <= maxLength) return value;
        return value.substring(0, maxLength - 3) + "...";
    }

    private static void saveBank(Bank bank) {
        try {
            bank.save(DATA_FILE);
        } catch (IOException exception) {
            System.out.println("Warning: could not save the latest change: " + exception.getMessage());
        }
    }

    private static byte[] hashPin(String pin, byte[] salt) {
        PBEKeySpec keySpec = new PBEKeySpec(pin.toCharArray(), salt, PIN_ITERATIONS, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(keySpec).getEncoded();
        } catch (Exception exception) {
            throw new IllegalStateException("PIN hashing is not available on this Java runtime.", exception);
        } finally {
            keySpec.clearPassword();
        }
    }

    private static final class Bank implements Serializable {
        private static final long serialVersionUID = 1L;
        private final Map<String, Account> accounts = new LinkedHashMap<>();
        private int nextAccountNumber = 100001;

        private static Bank load(Path path) throws IOException, ClassNotFoundException {
            if (!Files.exists(path)) return new Bank();
            try (ObjectInputStream input = new ObjectInputStream(Files.newInputStream(path))) {
                Object stored = input.readObject();
                if (!(stored instanceof Bank)) throw new IOException("The data file has an unknown format.");
                return (Bank) stored;
            }
        }

        private void save(Path path) throws IOException {
            Files.createDirectories(path.getParent());
            Path temporaryFile = path.resolveSibling(path.getFileName().toString() + ".tmp");
            try (ObjectOutputStream output = new ObjectOutputStream(Files.newOutputStream(temporaryFile))) {
                output.writeObject(this);
                output.flush();
            }
            try {
                Files.move(temporaryFile, path, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryFile, path, StandardCopyOption.REPLACE_EXISTING);
            }
        }

        private Account createAccount(String holderName, String accountType, String pin) {
            String accountNumber = String.valueOf(nextAccountNumber++);
            byte[] salt = new byte[16];
            RANDOM.nextBytes(salt);
            Account account = new Account(accountNumber, holderName, accountType, salt, hashPin(pin, salt));
            accounts.put(accountNumber, account);
            return account;
        }

        private Account findAccount(String accountNumber) {
            return accounts.get(accountNumber);
        }

        private void transfer(Account sender, Account recipient, BigDecimal amount) {
            sender.applyDebit(amount, "Transfer to " + recipient.getAccountNumber());
            recipient.applyCredit(amount, "Transfer from " + sender.getAccountNumber());
        }
    }

    private static final class Account implements Serializable {
        private static final long serialVersionUID = 1L;
        private static final BigDecimal SAVINGS_ANNUAL_RATE = new BigDecimal("0.04");
        private static final BigDecimal CURRENT_OVERDRAFT_ANNUAL_RATE = new BigDecimal("0.12");
        private static final BigDecimal CURRENT_OVERDRAFT_LIMIT = new BigDecimal("10000.00");

        private final String accountNumber;
        private final String holderName;
        private final String accountType;
        private final BigDecimal overdraftLimit;
        private final byte[] pinSalt;
        private final byte[] pinHash;
        private BigDecimal balance = new BigDecimal("0.00");
        private final List<Transaction> transactions = new ArrayList<>();
        private YearMonth lastInterestMonth;

        private Account(String accountNumber, String holderName, String accountType,
                        byte[] pinSalt, byte[] pinHash) {
            this.accountNumber = accountNumber;
            this.holderName = holderName;
            this.accountType = accountType;
            this.overdraftLimit = accountType.equals("Current") ? CURRENT_OVERDRAFT_LIMIT : BigDecimal.ZERO;
            this.pinSalt = pinSalt;
            this.pinHash = pinHash;
        }

        private String getAccountNumber() { return accountNumber; }
        private String getHolderName() { return holderName; }
        private String getAccountType() { return accountType; }
        private BigDecimal getBalance() { return balance; }
        private BigDecimal getOverdraftLimit() { return overdraftLimit; }
        private BigDecimal getAvailableOverdraft() {
            BigDecimal used = balance.negate().max(BigDecimal.ZERO);
            return overdraftLimit.subtract(used).max(BigDecimal.ZERO);
        }
        private List<Transaction> getTransactions() { return new ArrayList<>(transactions); }

        private boolean verifyPin(String pin) {
            if (pin == null || !pin.matches("\\d{" + PIN_LENGTH + "}")) return false;
            return MessageDigest.isEqual(pinHash, hashPin(pin, pinSalt));
        }

        private void deposit(BigDecimal amount) {
            applyCredit(amount, "Cash deposit");
        }

        private boolean withdraw(BigDecimal amount) {
            if (!canWithdraw(amount)) return false;
            applyDebit(amount, "Cash withdrawal");
            return true;
        }

        private boolean canWithdraw(BigDecimal amount) {
            return amount != null && amount.compareTo(BigDecimal.ZERO) > 0
                    && amount.scale() <= 2
                    && balance.subtract(amount).compareTo(overdraftLimit.negate()) >= 0;
        }

        /** Returns null if this account has already been processed during the month. */
        private BigDecimal processMonthlyInterest(YearMonth month) {
            if (month.equals(lastInterestMonth)) return null;
            lastInterestMonth = month;

            BigDecimal monthlyRate;
            BigDecimal amount;
            if (accountType.equals("Savings") && balance.signum() > 0) {
                monthlyRate = SAVINGS_ANNUAL_RATE.divide(new BigDecimal("12"), 10, RoundingMode.HALF_UP);
                amount = balance.multiply(monthlyRate).setScale(2, RoundingMode.HALF_UP);
                if (amount.signum() > 0) applyCredit(amount, "Monthly savings interest");
            } else if (accountType.equals("Current") && balance.signum() < 0) {
                monthlyRate = CURRENT_OVERDRAFT_ANNUAL_RATE.divide(new BigDecimal("12"), 10, RoundingMode.HALF_UP);
                amount = balance.abs().multiply(monthlyRate).setScale(2, RoundingMode.HALF_UP).negate();
                if (amount.signum() < 0) applyDebit(amount.abs(), "Monthly overdraft charge");
            } else {
                amount = BigDecimal.ZERO.setScale(2);
            }
            return amount;
        }

        private void applyCredit(BigDecimal amount, String description) {
            balance = balance.add(amount).setScale(2, RoundingMode.UNNECESSARY);
            transactions.add(new Transaction(LocalDateTime.now(), description, amount, balance));
        }

        private void applyDebit(BigDecimal amount, String description) {
            BigDecimal debit = amount.negate();
            balance = balance.add(debit).setScale(2, RoundingMode.UNNECESSARY);
            transactions.add(new Transaction(LocalDateTime.now(), description, debit, balance));
        }
    }

    private static final class Transaction implements Serializable {
        private static final long serialVersionUID = 1L;
        private final LocalDateTime dateTime;
        private final String description;
        private final BigDecimal amount;
        private final BigDecimal balanceAfter;

        private Transaction(LocalDateTime dateTime, String description,
                            BigDecimal amount, BigDecimal balanceAfter) {
            this.dateTime = dateTime;
            this.description = description;
            this.amount = amount;
            this.balanceAfter = balanceAfter;
        }

        private LocalDateTime getDateTime() { return dateTime; }
        private String getDescription() { return description; }
        private BigDecimal getAmount() { return amount; }
        private BigDecimal getBalanceAfter() { return balanceAfter; }
    }
}
