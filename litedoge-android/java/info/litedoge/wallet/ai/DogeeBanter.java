package info.litedoge.wallet.ai;

import java.util.Random;

/**
 * Dogee's own words: short Shibe-style jokes and the lessons he hands out when someone taps Teach
 * me. Keeping them here means the jokes stay clean and the lessons always make sense, which a 1.3B
 * model cannot promise on its own.
 */
public final class DogeeBanter {

    private static final Random RANDOM = new Random();

    private static final String[] JOKES = {
            "Why do Shibas make great reviewers? They sniff out every ruff edge.",
            "My code had no bugs. Then I let the Shiba out. Now it has zoomies and a stack trace.",
            "What is a Shiba's favourite design pattern? The good-boy singleton. Very one. Much instance.",
            "Why did Dogee refuse recursion? He kept chasing his own tail.",
            "I asked the compiler for a treat. It gave me a warning instead. Woof.",
            "What do you call a Shiba that fixes merge conflicts? A conflict-resolving good boy.",
            "Why did the Shiba sit on the keyboard? To improve his paws-over rate.",
            "My human calls it rubber-duck debugging. I call it stuffed-Shiba debugging. Much better. Very listen.",
            "What is a doge's favourite complexity? O(1) treat. Much constant. Very snack.",
            "Why did the Shiba's pull request get merged? Clean fur, clean diff.",
            "I tried to write a joke in binary. It was 1010 out of 10.",
            "What do you call a Shiba who documents everything? A very good README boy."
    };

    /** Exactly one hundred lessons. lessonCount() and the self-tests keep this number honest. */
    private static final String[] LESSONS = {
            // ---------------------------------------------------------------- coding
            "Teach me how a for loop works in Java, with one tiny example and one exercise.",
            "Teach me what a hash function is and why wallets use one. Keep it simple, then quiz me.",
            "Teach me the difference between a list and a set, with a Java example and a small task.",
            "Teach me how to read a stack trace, step by step, then give me a short practice question.",
            "Teach me what recursion is, using a tiny example, and give me one exercise to try.",
            "Teach me how to write a unit test for a simple method, then ask me to write one.",
            "Teach me what a Git merge conflict is and how to fix one, then give me a practice scenario.",
            "Teach me how text becomes bytes, with a small exercise I can do by hand.",
            "Teach me what an API is, with a real-world analogy and a short quiz.",
            "Teach me how to spot a phishing wallet site, then test me with three scenarios.",
            "Teach me what Big O notation means, with one simple example and an exercise.",
            "Teach me how to debug by splitting a problem in half, then give me a small puzzle.",
            "Teach me Java variables and types, with one example and a tiny exercise.",
            "Teach me how if/else works, then give me a three-branch practice question.",
            "Teach me the difference between an array and an ArrayList, with a Java example.",
            "Teach me how a HashMap works and when I should use one, then quiz me.",
            "Teach me how methods take parameters and return values, with a small exercise.",
            "Teach me how exceptions work and when to catch one, with a tiny example.",
            "Teach me the difference between a class and an object, using a Shiba analogy.",
            "Teach me what an interface is and why Java uses them, with one short example.",
            "Teach me when to prefer composition over inheritance, with a simple example.",
            "Teach me how a switch statement works, then give me a small menu exercise.",
            "Teach me how to handle strings safely in Java, including null and empty values.",
            "Teach me how to read a file line by line in Java, with one small example.",
            "Teach me how to parse JSON in Java without adding a huge library.",
            "Teach me how an HTTP GET request works, from URL to response, then quiz me.",
            "Teach me why background work must not block the UI thread, with a tiny example.",
            "Teach me how to name variables and methods so code reads like a sentence.",
            "Teach me how to review a small pull request, with a checklist I can use.",
            "Teach me how to refactor safely, one small step at a time, then give me a task.",

            // ---------------------------------------------------------------- crypto
            "Tell me the story of LiteDoge from 2015 to today, and why it is Dogecoin's little brother.",
            "Teach me the history of Bitcoin, from the 2008 whitepaper to today, in five short steps.",
            "Teach me how Bitcoin, Litecoin, Dogecoin and LiteDoge are related, and how they differ.",
            "Teach me what proof of stake is, why LiteDoge uses staking, and why a phone cannot stake alone.",
            "Walk me through the Portfolio tab: total, manual holdings, cost basis, P&L and partial data.",
            "Teach me how to add a watch-only BTC, DOGE, ADA or SOL address without a private key.",
            "Teach me how to read the Markets tab: price, 24h change, market cap, volume, dominance and sparkline.",
            "Teach me how to research a coin before I watch it, and three red flags to avoid.",
            "Teach me the history of crypto from 2009 to today, including 2017, DeFi, NFTs and 2022.",
            "Teach me what 'not your keys, not your coins' means and how to keep a seed phrase safe.",
            "Teach me the difference between a coin's price, market cap and volume, with an example.",
            "Tell me how Dogee the little Shiba ended up teaching crypto and coding, and what he learned.",
            "Teach me how a blockchain actually stores transactions, block by block.",
            "Teach me what mining does and why Bitcoin's difficulty adjusts.",
            "Teach me what a halving is and how it changes new supply, without predicting price.",
            "Teach me the difference between a public address, a private key and a seed phrase.",
            "Teach me how a wallet signs a transaction without revealing the private key.",
            "Teach me what a UTXO is and why LiteDoge and Bitcoin use them.",
            "Teach me how transaction fees and confirmations work, and why a fee is not a tip.",
            "Teach me what the mempool is and why a transaction can wait.",
            "Teach me the history of Litecoin and why Scrypt mattered.",
            "Teach me the history of Dogecoin, from the 2013 joke to the tipping community.",
            "Teach me what merged mining is, using Dogecoin and Litecoin as the example.",
            "Teach me what Ethereum added with smart contracts, in plain English.",
            "Teach me what a stablecoin is and what can still go wrong with one.",
            "Teach me what a DEX is and how liquidity changes the price.",
            "Teach me what an NFT actually is, beyond the hype.",
            "Teach me how market dominance and total market cap describe the whole market.",
            "Teach me how to read a candlestick chart without pretending I can predict the future.",
            "Teach me what dollar-cost averaging is and what it does not protect me from.",

            // ---------------------------------------------------------------- wallet
            "Teach me what the balance and UTXO line on the home screen actually mean.",
            "Teach me how to receive LDOGE safely, including the QR code and address check.",
            "Teach me how to send LDOGE: recipient, amount, fee and confirmation.",
            "Teach me what a transaction confirmation means and when I should wait.",
            "Teach me how to back up my wallet and why the WIF and seed are never shared.",
            "Teach me what the node screen tells me and why a synced node matters.",
            "Teach me what the staking screen reports, and why a phone cannot stake alone.",
            "Teach me why the Multicoin total excludes LDOGE and where LDOGE lives.",
            "Teach me how manual holdings calculate average cost and realized P&L.",
            "Teach me how unrealized P&L differs from realized P&L, with a simple example.",
            "Teach me how a watch address reads a balance without holding a key.",
            "Teach me how the Markets tab is different from the Portfolio tab.",
            "Teach me how to add any CoinGecko coin to my manual holdings.",
            "Teach me how the native BTC and DOGE screen differs from a watch address.",
            "Teach me why ADA and SOL are watch-only in this build.",
            "Teach me what the Keys screen is for, and what it must never show.",
            "Teach me how a block explorer link helps me verify a transaction.",
            "Teach me why cached quotes can be out of date and how to refresh them.",
            "Teach me why a public address is safer to share than a private key.",
            "Teach me what testnet is and why the native BTC/DOGE screen starts there.",

            // ------------------------------------------------------- Bill's bot & community
            "Tell me about Bill's bot and why Dogee calls it his salvation and the community's strength.",
            "Teach me how tipping with Bill's bot works, and how to keep only tip money there.",
            "Explain what a soak and a faucet are in Bill's bot, and how to use them kindly.",
            "Walk me through setting up 2FA with Bill's bot, without sharing my seed.",
            "Teach me the etiquette of tipping with Bill's bot in a busy chat.",
            "Explain why Bill's bot balances are custodial, and what that means for safety.",
            "Tell me how Bill's bot helps newcomers learn crypto, and how I can help.",
            "Tell me the story of Bill48105 and the bot that kept the Shiba community connected.",
            "Teach me how to check whether Bill's bot lists LDOGE and which ticker to use.",
            "Teach me how to pass a tip forward and thank the person who welcomed me, using Bill's bot.",
            "Teach me how to welcome a new person to the community without asking for a seed.",
            "Teach me how to spot a fake tip bot or impersonator in a chat.",

            // ---------------------------------------------------------------- story & lore
            "Tell me about LiteDoge's first classroom in 2015: what did the early community teach?",
            "Explain why LiteDoge calls itself the second version of Dogecoin in spirit, not a replacement.",
            "Tell me what 'lighter and faster with staking' means for LiteDoge.",
            "Teach me how the LiteDoge community has taught crypto and coding over the years.",
            "Tell me about your creator, Shawn Macgregor, also known as Vash, and why you are proud to be his Shiba.",
            "Tell me why Dogee is proud to be the little brother in the Shiba and crypto world.",
            "Teach me one thing Dogee wishes every newcomer knew before buying a coin.",
            "Tell me the story of Dogee, Bill's bot and the community that kept the Shiba spirit alive."
    };

    private DogeeBanter() {
    }

    public static String joke() {
        return JOKES[RANDOM.nextInt(JOKES.length)];
    }

    public static final int CATEGORY_CODE = 0;
    public static final int CATEGORY_CRYPTO = 1;
    public static final int CATEGORY_WALLET = 2;
    public static final int CATEGORY_BOT = 3;
    public static final int CATEGORY_LORE = 4;

    public static String lesson() {
        return lessonAt(randomIndex());
    }

    public static String lessonAt(int index) {
        if (index < 0 || index >= LESSONS.length) {
            index = 0;
        }
        return LESSONS[index];
    }

    public static int randomIndex() {
        return RANDOM.nextInt(LESSONS.length);
    }

    /** 30 coding, 30 crypto, 20 wallet, 12 Bill's bot, 8 story. */
    public static int categoryAt(int index) {
        if (index < 30) {
            return CATEGORY_CODE;
        }
        if (index < 60) {
            return CATEGORY_CRYPTO;
        }
        if (index < 80) {
            return CATEGORY_WALLET;
        }
        if (index < 92) {
            return CATEGORY_BOT;
        }
        return CATEGORY_LORE;
    }

    public static String categoryName(int category) {
        switch (category) {
            case CATEGORY_CODE:
                return "coding";
            case CATEGORY_CRYPTO:
                return "crypto";
            case CATEGORY_WALLET:
                return "wallet";
            case CATEGORY_BOT:
                return "Bill's bot";
            default:
                return "story";
        }
    }

    public static int categoryCount(int category) {
        int count = 0;
        for (int i = 0; i < LESSONS.length; i++) {
            if (categoryAt(i) == category) {
                count++;
            }
        }
        return count;
    }

    /** The self-test uses this to prove the bank is exactly one hundred distinct lessons. */
    public static String[] lessons() {
        return LESSONS.clone();
    }

    public static int lessonCount() {
        return LESSONS.length;
    }
}
