// Copyright (c) 2010 Satoshi Nakamoto
// Copyright (c) 2009-2021 The Bitcoin Core developers
// Distributed under the MIT software license, see the accompanying
// file COPYING or http://www.opensource.org/licenses/mit-license.php.

#include <kernel/chainparams.h>

#include <chainparamsseeds.h>
#include <consensus/amount.h>
#include <consensus/merkle.h>
#include <consensus/params.h>
#include <hash.h>
#include <chainparamsbase.h>
#include <logging.h>
#include <primitives/block.h>
#include <primitives/transaction.h>
#include <script/interpreter.h>
#include <script/script.h>
#include <uint256.h>
#include <util/strencodings.h>

#include <algorithm>
#include <cassert>
#include <cstdint>
#include <cstring>
#include <type_traits>

static CBlock CreateGenesisBlock(const char* pszTimestamp, const CScript& genesisOutputScript, uint32_t nTimeTx, uint32_t nTimeBlock, uint32_t nNonce, uint32_t nBits, int32_t nVersion, const CAmount& genesisReward)
{
    CMutableTransaction txNew;
    txNew.nVersion = 1;
    txNew.nTime = nTimeTx;
    txNew.vin.resize(1);
    txNew.vout.resize(1);
    txNew.vin[0].scriptSig = CScript() << 0 << CScriptNum(42) << std::vector<unsigned char>((const unsigned char*)pszTimestamp, (const unsigned char*)pszTimestamp + strlen(pszTimestamp));
    txNew.vout[0].SetEmpty();

    CBlock genesis;
    genesis.nTime    = nTimeBlock;
    genesis.nBits    = nBits;
    genesis.nNonce   = nNonce;
    genesis.nVersion = nVersion;
    genesis.vtx.push_back(MakeTransactionRef(std::move(txNew)));
    genesis.hashPrevBlock.SetNull();
    genesis.hashMerkleRoot = BlockMerkleRoot(genesis);
    return genesis;
}

/**
 * Build the genesis block. Note that the output of its generation
 * transaction cannot be spent since it did not originally exist in the
 * database.
 *
 * CBlock(hash=000000000019d6, ver=1, hashPrevBlock=00000000000000, hashMerkleRoot=4a5e1e, nTime=1231006505, nBits=1d00ffff, nNonce=2083236893, vtx=1)
 *   CTransaction(hash=4a5e1e, ver=1, vin.size=1, vout.size=1, nLockTime=0)
 *     CTxIn(COutPoint(000000, -1), coinbase 04ffff001d0104455468652054696d65732030332f4a616e2f32303039204368616e63656c6c6f72206f6e206272696e6b206f66207365636f6e64206261696c6f757420666f722062616e6b73)
 *     CTxOut(nValue=50.00000000, scriptPubKey=0x5F1DF16B2B704C8A578D0B)
 *   vMerkleTree: 4a5e1e
 */
static CBlock CreateGenesisBlock(uint32_t nTimeTx, uint32_t nTimeBlock, uint32_t nNonce, uint32_t nBits, int32_t nVersion, const CAmount& genesisReward)
{
    const char* pszTimestamp = "plz time stamp. stahp";
    const CScript genesisOutputScript = CScript();
    return CreateGenesisBlock(pszTimestamp, genesisOutputScript, nTimeTx, nTimeBlock, nNonce, nBits, nVersion, genesisReward);
}

/**
 * Main network on which people trade goods and services.
 */
class CMainParams : public CChainParams {
public:
    CMainParams() {
        strNetworkID = CBaseChainParams::MAIN;
        consensus.signet_blocks = false;
        consensus.signet_challenge.clear();

        consensus.BIP34Height = 339994;
        consensus.BIP34Hash = uint256S("000000000000000237f50af4cfe8924e8693abc5bd8ae5abb95bc6d230f5953f");
        consensus.powLimit = uint256S("00000fffffffffffffffffffffffffffffffffffffffffffffffffffffffffff");
        consensus.bnInitialHashTarget = uint256S("0000000000ffffffffffffffffffffffffffffffffffffffffffffffffffffff"); // ~arith_uint256(0) >> 40;

        consensus.nTargetTimespan = 16 * 60;
        consensus.nStakeTargetSpacing = 4 * 60;
        consensus.nTargetSpacingWorkMax = 12 * consensus.nStakeTargetSpacing; // 2-hour
        consensus.nPowTargetSpacing = consensus.nStakeTargetSpacing;
        consensus.nStakeMinAge =  8 * 60 * 60;
        consensus.nStakeMaxAge = 60 * 60 * 24 * 90;
        consensus.nModifierInterval = 10 * 60;
        consensus.nCoinbaseMaturity = 500;

        consensus.fPowAllowMinDifficultyBlocks = false;
        consensus.fPowNoRetargeting = false;
        consensus.nRuleChangeActivationThreshold = 1815; // 90% of 2016
        consensus.nMinerConfirmationWindow = 2016; // nPowTargetTimespan / nPowTargetSpacing

        consensus.SegwitHeight = 455470;

        consensus.nMinimumChainWork = uint256S("0x0000000000000000000000000000000000000000000000000000000000000000");
        consensus.defaultAssumeValid = uint256S("0x0000000000000000000000000000000000000000000000000000000000000000");

        /**
         * The message start string is designed to be unlikely to occur in normal data.
         * The characters are rarely used upper ASCII, not valid as UTF-8, and produce
         * a large 32-bit integer with any alignment.
         */
        pchMessageStart[0] = 0x65;
        pchMessageStart[1] = 0x44;
        pchMessageStart[2] = 0x15;
        pchMessageStart[3] = 0x06;
        nDefaultPort = 17014;
        nPruneAfterHeight = 100000;
        m_assumed_blockchain_size = 2;

        genesis = CreateGenesisBlock(1426450258, 1426450258, 925125, 0x1e0fffff, 1, 0);
        consensus.hashGenesisBlock = genesis.GetHash();
        assert(consensus.hashGenesisBlock == uint256S("0x0000032101032f27e7cdddb1196353f7fc9e1b6294717432135add95534f67c6"));
        assert(genesis.hashMerkleRoot == uint256S("0x6e8089863e3811437cca6029c8eb113e0ddec4cb553e7cfdf8944c964cf86832"));

        // Note that of those which support the service bits prefix, most only support a subset of
        // possible options.
        // This is fine at runtime as we'll fall back to using them as an addrfetch if they don't support the
        // service bits we want, but we should get them updated to support all service bits wanted by any
        // release ASAP to avoid it where possible.

        base58Prefixes[PUBKEY_ADDRESS] = std::vector<unsigned char>(1,90);
        base58Prefixes[SCRIPT_ADDRESS] = std::vector<unsigned char>(1,8);
        base58Prefixes[SECRET_KEY] =     std::vector<unsigned char>(1,171);
        base58Prefixes[EXT_PUBLIC_KEY] = {0x04, 0x88, 0xB2, 0x1E};
        base58Prefixes[EXT_SECRET_KEY] = {0x04, 0x88, 0xAD, 0xE4};

        // human readable prefix to bench32 address
        bech32_hrp = "pc";

        vFixedSeeds = std::vector<uint8_t>(std::begin(chainparams_seed_main), std::end(chainparams_seed_main));

        fMiningRequiresPeers = true;
        fDefaultConsistencyChecks = false;
        fRequireStandard = true;
        m_is_test_chain = false;
        m_is_mockable_chain = false;

        checkpointData = {
            {
                {        0, uint256S("0x0000032101032f27e7cdddb1196353f7fc9e1b6294717432135add95534f67c6") },
                {    25000, uint256S("0xc6f8db69b0143455639469234389ab3c7787c71a73329f54417e2ed37ddd9898") },
                {    50000, uint256S("0xe2518a90420c32e88445952b694821b7eeafde7dd8f5162d8483fc66d3b7983f") },
                {    75000, uint256S("0xe8804f389ed84815a8f9b68b9b6778541833be1816e951bdc00d16d66bd268f6") },
                {   100000, uint256S("0x66c3dc5287b869c16509347d5962b3adfc9e52823a0a965e8076fc261ebfd9ef") },
                {   125000, uint256S("0x52b16eb06fcfc9c5a1637875599323abc68fcc0261d89c6e910815f0c696c840") },
                {   150000, uint256S("0x2e9e1efbde6baae8b4b26a0fd0eae4d41977fa43d1ebbc14bb8275d0c5a7bd3b") },
                {   175000, uint256S("0x94b632822919c65642e6468649dbc126752ad25624a8d53941efd11001547d73") },
                {   200000, uint256S("0xe517d2b6f40d92f9450afecb435ebb70edd4f8a188ecc0117b08602d9320bd75") },
                {   225000, uint256S("0xe8e968401c6ce8442a17baad23bc56b53a26b93f5aa9e07bd90728643c02c962") },
                {   250000, uint256S("0x0c1699cac3f435c6afd23143102064891549fd64c0018d0a2d82636d51c4390f") },
                {   275000, uint256S("0xcf2b8ef063c6ba74072e2b3b672c67983f04ce56f08903c0e4918739f5c014ea") },
                {   300000, uint256S("0x1d589c00e8bea984edd81d1c985acad28af6f513f71c4303d8fedecb9cc9f965") },
                {   325000, uint256S("0x582dbd9e136bfb091d5640cbd0fe78cf9f93b5cd6eb65ddeb22c4b5dfa5234f0") },
                {   350000, uint256S("0x671d3175caa7cb41570fe360b7d2939cc5e76f878e8f7bcac8298f8fd555e916") },
                {   375000, uint256S("0x62c1ba7e274cd7c2e51f202acde7fc9c43e1e66a1bf19a0893f4a425faa7d862") },
                {   400000, uint256S("0x1557b8443a9de9ef1cbb914f3e7fb3891b2160d3ea18dbd1f46d1756548570b5") },
                {   425000, uint256S("0x7b1cbeb651a5eb3b78214dad159d45beb66ac45afa0c4ff11e2c56931c0ee5f9") },
                {   450000, uint256S("0xdb318f0e5e3337d8ce089bbccd8d30521a209213c9decfdefe3521e0efacad06") },
                {   475000, uint256S("0x29d26578cce5b6605eb1e32e740e0dc430a977137750f974f31450a290b35aa5") },
                {   500000, uint256S("0x5b5f21b3ff0d909bc130a2389955975cc6e58bc676ade61673434fe8d930f3c8") },
                {   525000, uint256S("0x7b04ff2bd1156b60bbfc93572fac562f71499c69ab3a3ce93aa0a65bb2a5b04e") },
                {   550000, uint256S("0xfded016712b762d213cc7fd183244c94bc17f27e0527e1415840371e864c4e70") },
                {   575000, uint256S("0x4501a15c37ebc0bea497589e456e389e60b951a8631ffecc5ad84a259735b6a4") },
                {   600000, uint256S("0x3bdf1f7d71cb95cebb66dda6bc860fe4de9580a0683adb3f84b560b139054197") },
                {   625000, uint256S("0x4d76ed0061eb6b5b0a45e281ac8c37f7fed0bc9654b349bd0ef8dd3ad409390a") },
                {   650000, uint256S("0x7bb14727e701c8ec6fabc4dcb8782c9d8de64ddde309a494d9e0aa4abf0998b3") },
                {   675000, uint256S("0x6244ad135eb858822ed134869847c0225c6eae941545cbc08e3d9dc652d36bd7") },
                {   700000, uint256S("0x16c6932214d30322de1539f419996576b1c6d1986585d247080787f165a5bf35") },
                {   725000, uint256S("0xc37cb0580b2c5eab39b49fb0ce4986db1ff24e01a3071416f06e160daf03a4c3") },
                {   750000, uint256S("0xbb633d27d2a1e1effe6cb28aacbb2ebee5d8315f8ea65b21a66f185ec4507cc8") },
                {   775000, uint256S("0x51b57363f77bfca0fab7b082b0b723d97b10e094880cdd06a766b73cce145ffe") },
                {   800000, uint256S("0xe9a3372cd2b6a5c1fc74818775b8a364de3c8b20db810dd238eac0ab85c1c1d3") },
                {   825000, uint256S("0x50d028a8796bdcfb0fceecbcaceaabee9e3479b4fa4409a1e47a8a91faed2012") },
                {   850000, uint256S("0x80c2dd26db09fd09b1f681f608c512587c1d1e5d783536fa28c9e75a138f5ca8") },
                {   875000, uint256S("0x2aeba23079d659ca2c19102621f3e12919997e3317c545a4c866702775300cd0") },
                {   900000, uint256S("0xc059a2de4bb0136f2c0af90c89f2645a70abca796b718452b92ee97a9e04a36b") },
                {   925000, uint256S("0xaef86d6ebdb079f96d2735d79532a0e6ea5ff0b6926c3ab73144adbbb2d1bc6a") },
                {   950000, uint256S("0x3d27a73f0fa20a3d5620c1e3e428849bd572d66178ba08081dcb9e4afcde71eb") },
                {   975000, uint256S("0xdf7940cf2d3dc6d56ab7569d2a1d60599cb9e0fda06ad6c1d3c2fb7d4fa38ffb") },
                {  1000000, uint256S("0x24377a41647b0918f5c44578679c12ae8842dcbc497fd5413da5a898705a7aa3") },
                {  1025000, uint256S("0x4020a32189cadb70a9d39c1b740bbcf7277ff13d78bdc89a65d7f93683bb9d1b") },
                {  1050000, uint256S("0x5168a18bcabea57badb6e6d8c6ecfff860ce01010999878cacea9583b4194f83") },
                {  1075000, uint256S("0x1a19d439c86640b4e71662ff2b2c1bd5ad59ba7328f001ddf3a34523be42d5af") },
                {  1100000, uint256S("0xd96b9b58d11c9c846564ee115d3e36f91aac0d663d751288c398fd349fe077c9") },
                {  1125000, uint256S("0xe2ac555437cafe1dad629537eae47650f0d7ba0dd52f420fff2b3efb6303d5fb") },
                {  1150000, uint256S("0x9ca5f06a02ba9387bfe2442b0db73f9ef7dd844d7e0dd02b492c1a2d939f838e") },
                {  1175000, uint256S("0xa3e40fafbac1f8845573f479e6f739ae9fa6dfc8cfaec8495d5fcbeec3674630") },
                {  1200000, uint256S("0xd5d0dbec072e43d794bc57e2d88fa003d9916978da4108435f43098a5cd78c50") },
                {  1225000, uint256S("0x498e7408dac173b6b9297915c9e5b785b16d416e3c84dc84d1dd54ccf610a247") },
                {  1250000, uint256S("0x00b92aca7f6f1d278e98563581afc545782c23d0da917083b42dd19757b03145") },
                {  1275000, uint256S("0xe8bc07f2522f44ab47540cb59174166a4c36fcae3abb36765274fbcc86cde7ba") },
                {  1300000, uint256S("0x5f818bdb6704f5065ffb0d38d5473b09eab5696fd012ef0b290b27ddad75fe09") },
                {  1325000, uint256S("0x764e2615ee0d90de299a85cd2a5de5bd6fec89b9b8130c21f6de8e65d64d7675") },
                {  1350000, uint256S("0x52cd6bfc7c02437448d9c9dd5ef4ec3968a8afc9e4d7e6bcb1042f0aab705daa") },
                {  1375000, uint256S("0x5495569430959668460f71075a86f4e41182725f0c9c9f526cf1feed7ae13740") },
                {  1400000, uint256S("0x3d88b60e2f6bf7d7e78c752d797811d4c1efd7a4211c1457585ec375552371fd") },
                {  1425000, uint256S("0xafed011ae4a0a09bfcde360f71a6301b8b20d5f67dcf63b9813665aa9ed7790d") },
                {  1450000, uint256S("0xf8ea1903e7f25723d214bbb942b4344290062d783a063e2f98ffc0b22a1e4df2") },
                {  1475000, uint256S("0x1af9030049d4ff03f7221ddfe9fcaac76d27b7797dd323fd03713c5b478a0353") },
                {  1500000, uint256S("0x97385486ca2652ceff14685ad2dc269e8ff5668f826615761e174bd926eb0633") },
                {  1525000, uint256S("0x1a63097df0156cac97d29991c150f2523b8c45aa67f8a7ca5bc7882cb0a0a51d") },
                {  1550000, uint256S("0x433dae711cc865a4d025bc7468bc70eb0281b95db62c82b610590330c6b3c28b") },
                {  1575000, uint256S("0x02d19ad20d42736b6e675e681f7d898bb75fc049caa082770d85c9a3947472b2") },
                {  1600000, uint256S("0xe70b72565caa8431c4e2e2269b8a3331f707d2eb75169bdaeaf1eb39736b70d2") },
                {  1625000, uint256S("0x9676ab42f0c55d78e79f8c4204a99364054f6a59333055434559b4579b6d494e") },
                {  1650000, uint256S("0xd234d77d88eb015e7f0427e7a9a53ac650dbb08c4372fc5e8f0fbd0ce98713f5") },
                {  1675000, uint256S("0x9f3e16683127424f99967a6f4f49135a506fb763dc4e3b98493754031611ba7d") },
                {  1700000, uint256S("0xcd2441a689f3b6a369dcfd9324f223c4b1eb005d4be7123f986adbc52a8d4796") },
                {  1725000, uint256S("0x12eafe87261258df31838282af4c91dda55eb24aa3377f42296c075c21abba42") },
                {  1750000, uint256S("0x89828f19696018b95cdbedf5990aa541b0559f61b53c365eb42fa292632263c9") },
                {  1775000, uint256S("0xf0ba3e4d1f0958de5ff6d1e22d0c692b8944f1b64785cb0daad59155f31c431f") },
                {  1800000, uint256S("0x02b6d682836b05f53fc85a0eca90d845131ce8985798a74b923d3de4d679bf4c") },
                {  1825000, uint256S("0x9befde3f58aae3bd107a6a9d2ef6eb63023ed99d7a977246dbfcfb16c0dcd250") },
                {  1850000, uint256S("0x7584a068331cc69900a683617713ddf2af7d4f1a476480648c82e16cb1ce9ddd") },
                {  1875000, uint256S("0x1ba3d770abc308cc63743611dfc960081cab6fca209bb82dc80e8a9d17d2d6d2") },
                {  1900000, uint256S("0xc834124386d368c280f81f4f48677affc1cdef64ee3380d85b04b5c1f00131d7") },
                {  1925000, uint256S("0xf2933ca4d3c1bc551f84f31a22eee8e407c230e205c4dde8c13538c15bd6c637") },
                {  1950000, uint256S("0x41dbdc10a53c5a010bcac3b8cd71c9e08701e1f2361736fd71c284c2676e4931") },
                {  1975000, uint256S("0x6746e5a4ef6e0deb53716f3fa168b2e416774fee8230f3945b3139982f7f79ea") },
                {  2000000, uint256S("0x5fc1a697c6b49a1918322501d9d218c2e68170a517541b2bafdd381bdaa6a7d1") },
                {  2025000, uint256S("0x83372187eba92b0549141b28c86b8e3192737cfe01115310884b6a2b491ed5a4") },
                {  2050000, uint256S("0x93a6f3f78c1cd119e5baacd85aeca0dc619d62fdd805c8f6e7b44ab0d53f5381") },
                {  2075000, uint256S("0x708f8a82e7cf0c37b500b5b16c48be6745a46d6cf8b7151500209918351274d0") },
                {  2100000, uint256S("0x9d04bfff84c1366483f2577c86b677b3368c3fb11955ec00d8a7cba0c9418fe7") },
                {  2125000, uint256S("0x475baba4f342089c4d5ebd2c311e1683e7e44b600193e601928120710b915c5e") },
                {  2150000, uint256S("0x57f4d95644a03c469f88abde8fde2598138beee817caa5e1353e87abe1426406") },
                {  2175000, uint256S("0x0c13cf8c756f8060adf2c24dd5be68c1f377c445e685e7160559b9a08b2df408") },
                {  2200000, uint256S("0x47b2bf72fb7b8eafa201721fe047bac2b0faabc5aa739df8fb652a94c31d62fe") },
                {  2225000, uint256S("0xf13ef95d7e53628219bad285c646f90f0815f79eef794f5f412d17a8d03b24d8") },
                {  2250000, uint256S("0x51feaaeaad35c000fe36cba2519795e56b5214d20215b3e7c9e8a07f098b2e96") },
                {  2275000, uint256S("0xa97b87aca92cc45f7db2a91e268574ac2078fcce805947c0f5c6d649089d1b9b") },
                {  2300000, uint256S("0x0fb119a44047163f2af374398ecd378aed7e40464c92cdb417883bd9d1596b06") },
                {  2325000, uint256S("0xe216a65101134dac9de9d7f79c767b71f4ef6b21766e87aa5ef6ed87f97a2642") },
                {  2350000, uint256S("0x2a88412addae4e7a792156260911785b6f6e38ff29ccacf3a7aa4179d64cae50") },
                {  2375000, uint256S("0xe741d3d4f49ef3bee1266262565c5bcaf2e7377ed08a5c1bc28acbb0c88632db") },
                {  2400000, uint256S("0xfbe34eb653d4aa77b946b2914ad89d9073d82139fe89056f44ce5ea833c47874") },
                {  2425000, uint256S("0x6e7f9deabbdde2d61f6d1e3895dcb6e8598b908cb07b15b1653988dbed90ac34") },
                {  2450000, uint256S("0x5ea5a9342a371c88e763f18275ffae6347c1bd6c7ca12776c9563c3bbc3b2163") },
                {  2475000, uint256S("0x40ae9b6471b9c24552acea368c76d74ee4d6accb65df8d42874b4406c324b1e2") },
                {  2500000, uint256S("0x1aa02240052528ea82fa83055524ea6c2c6b4acf6c24ff219ff80c085afb6a50") },
                {  2525000, uint256S("0x98527b97243044fdbca39288eeab6b7d217c5d205e34284321dc81ad61404252") },
                {  2550000, uint256S("0x02828d8bef2138fb33f274eba07e9bb7aa08d1e81230eb23a21f14b48b5fe3c4") },
                {  2575000, uint256S("0x1245370c413c1668e82e1b6b1646480e112bff312181e80a8d030bd2a3b9a618") },
                {  2600000, uint256S("0x5758da40c83d4417a7b83666ce9b0e0de3aa59172b6bd31b022f63e5f6144a0e") },
                {  2625000, uint256S("0xc2e37d21c5034dab79106446eb06a3e8a4ec536631c8ee1aac0feb14b089a7a1") },
                {  2650000, uint256S("0x1aef6e53abb0a5870084427ea53f14404b5bdcf1d5892406e5f2b848eee3691a") },
                {  2675000, uint256S("0xfef485f68518efa5476408cd5b434b9e584ac6fa19fa988fed325900a19732a9") },
                {  2700000, uint256S("0x863a6148b7de6add3f6f28129d83b754ff9e677c6ff1c7c53722553e65b03d81") },
                {  2725000, uint256S("0xc388bbf797f16b2ba41783db8414b55e132abd52c91f1f667e470fbfcc390e3f") },
                {  2750000, uint256S("0xdfe43f2bae4b048e3da76014a4bcf9c3bcf20f949627d63670e862a12231a96a") },
                {  2775000, uint256S("0x9d3b59ecc27d154287b69b3484ff1821e32e018b4bfcd7f29b2241cd5c588d54") },
                {  2800000, uint256S("0x63fb321514c94ef2f27e8dc491f59d24f7dfa5a7f4c11685d7cba03116deea82") },
                {  2825000, uint256S("0x89500e6a2c610c3f71f8f907d4e6a26d5c0dadecc96384a0a8add58f0e448b73") },
                {  2850000, uint256S("0xd74ad08a614c849bf155ac589b2710d9547cdc634592fdf811dfdb0162881140") },
                {  2875000, uint256S("0xe864a00a13a01c2efddc5b6e3de15d4b61736582f1e98d26685db07223f1b061") },
                {  2900000, uint256S("0xedde2f9ef2042c0f2e1d1e41a5d0e808f6a1b00105cbc5391394256b62d6b347") },
                {  2925000, uint256S("0x64746185160f10f99d997f86a8a7efd2fa5cbc2c751dd3e9bca5aaeada54b51b") },
                {  2950000, uint256S("0xc86f2800833ce43da3aee16ebbc8cf7fa1babaac24956f49e18f2ca474a25099") },
                {  2975000, uint256S("0x6d79e4b39920b29f6a729dfc7aaf13a1b7fec2dcff99cecbb69123aa90ffc3f7") },
                {  3000000, uint256S("0x37dda6d876516d5e10e90051bec6af6d119ea4b5ed15341ceda5da632d7d03db") },
                {  3025000, uint256S("0xc041629d990db7c6adabf90e41aef408835ee059eee668ff005e50496d65007f") },
                {  3050000, uint256S("0x4d706bb881687577d33f8684698da04a9780de3b8a574318c3bc2e5b75db09d0") },
                {  3075000, uint256S("0xe3d1f4fd36cd5adef4eb6195abe9bec21a27399ec54ba14ce44a9f418761582c") },
                {  3100000, uint256S("0x9cb444db23b150a8960e40a236bfa84d7ef4baff0ae1e8f325090ec90056ba10") },
                {  3125000, uint256S("0xa5bcc15552a4797c1af0172afcda4d426330795f9fa9eae3f367e0c382094fea") },
                {  3150000, uint256S("0xa7d7c35d2a2f539d5bdaf2b10b5120e39735cd81cb01bc7a8ba15fab8d0265f2") },
                {  3175000, uint256S("0x0e0e4f697b285575872aefafccc2f382948b94af9c901f71efdef81132331c13") },
                {  3200000, uint256S("0x224dae21a581d34452f78cb5ee1f1fd42ad34a314a907bcf64e2bccaae0b5371") },
                {  3225000, uint256S("0x4c0e161043f0fe60174b83812ebd496c84b8464e9da533f23c6c81aa7f74f7fb") },
                {  3250000, uint256S("0x8817a8e587f95a6021cfcc62052b13207d8cff2cc61b3bdd84c3abbf9b07d6a2") },
                {  3275000, uint256S("0xbeabb96cb385b4a3cfd1cfcb70275f95525a9dc9089d1fc09635f5a9e1cf3ccb") },
                {  3300000, uint256S("0x38dea4213b70234b8b48c2bb7cd9d0fc50905607abce528a71a4fcaa60ad61d4") },
                {  3325000, uint256S("0x230c291b5b1b16ab35b21b88bfbfcbdcab7b7472e4942f079fa44f0d9f125121") },
                {  3350000, uint256S("0xfec19b70b45b35b1b0f48043e3da4bda3c3f37dec31e04c89cad33b30ab8ccd0") },
                {  3375000, uint256S("0x72af4337358519a0b3bca7b6b98d31436127587b7c73844089a160256e68a902") },
                {  3400000, uint256S("0xb378df6ff0049b9cd1d3170e26dfbb7d2d022d8e60e163aad167b23550fc6f59") },
                {  3425000, uint256S("0xf502f8dc8b9a9309146940ab71f8ce6dc311536566f620e99d173b85122a0849") },
                {  3450000, uint256S("0x9e5be94304bf1297cd897cc19c79cf58d3d7a456d7940b715bc89aa0e28bba15") },
                {  3475000, uint256S("0xfc5fd136d2cfcf2dd522339171bd630f2fd4f3feab7aff515954a46a646acccd") },
                {  3500000, uint256S("0x6b78f4503525562dd25af65ca4503a39f952971b5fd2e156fec6902d6ecf7bed") },
                {  3525000, uint256S("0x479f6075d89df46e9dec468fc1805358ef8cae3290b9049d46aa1db2b393b58c") },
                {  3550000, uint256S("0x39e9eca8f65fccfef8a8d82e02c1bd2a2fe5533732854dfc98684e88b2f094f8") },
                {  3575000, uint256S("0x21fa5c3071df2344529db2af2ad32f527d92a61fd8cf575ec489a0398080a373") },
                {  3600000, uint256S("0xf088071944a095fb038a4c8374b4afbf65f6c5b5fd50e20889261366626a26ac") },
                {  3625000, uint256S("0x7cecd2505e62e80bf2a2d1cbbadf45189b922028cb4f8597cb72f8dca9375fe6") },
                {  3650000, uint256S("0x6a99179ee067b2953b35fd0eb9ff6e63c24434672f195f05ff46402406465bd0") },
                {  3675000, uint256S("0xff7b7b724ecbd0fbace791b11cee9eb6abce3897b88be58d29380d8c8ab784d2") },
                {  3700000, uint256S("0x489c84f41b143e5665654b3fc4b993a001d739ce48fb72ae14fa47009a37eebc") },
                {  3725000, uint256S("0x8e2452b097cc23f339114ea70011dd14e628b68fc92b200ba8ca6549735b79fd") },
                {  3750000, uint256S("0x310b83b33e48b9b9466f57fffa6844f3b418f7691f8b18b58b502b16c5f8b254") },
                {  3775000, uint256S("0x612a4714130f952e7e0b930426553edbabd19e08c6d860f85e24ae6104081fb8") },
                {  3800000, uint256S("0x0dcf5e12c5bb39711a1a1f2169829b6c5b76daf93b538fbf9dda3d81fb0ff90c") },
                {  3825000, uint256S("0xc96094616497d094e6e9eea64583e56cdfb5f76fc53418b850fabbe0ca1be710") },
                {  3850000, uint256S("0x8b1f2da5a7e51f50ac200bc54ddda751ef9c02bd9132a091ea38a86820b403ea") },
                {  3875000, uint256S("0x397b9a2fc59b6de07a3d662059fbf118a5c06adca67115b195fd048b18e7fae9") },
                {  3900000, uint256S("0x168791aac5e6f3bca9811e83f11ee03d78ee399bb5ece3c08d973d080bfefd93") },
                {  3925000, uint256S("0x46fe0ed173689e3269080d0953458e6ac2a41e2f8bf7148a1e8175e5fadbc65e") },
                {  3950000, uint256S("0x94c09a0d652f03b2142bf5880c18a13d86b561a01b0512771393c8e372756a61") },
                {  3975000, uint256S("0x3daf27d471c8f7292e5be9404e8e9b4da8d78fb7b25f477ca34bfbe77eb1c154") },
                {  4000000, uint256S("0x62364c43dfc17df7b236770b7a97d4cce78601d2b349bd0698ae1611e85bef21") },
                {  4025000, uint256S("0x920237a16587a825c5e4d273bcaa4387da88eaebbd3bce8cc1c65837b53c5d72") },
                {  4050000, uint256S("0xeaf5a69dd0d14f90ae40fd21273d5f2902b2d18457a65ae33aebb0cb9cb41c47") },
                {  4075000, uint256S("0x5b53d7fc0f60d7651cf65544d639b0561415237d074330eec37f10da6d500673") },
                {  4100000, uint256S("0x890a80610ab9e7cee65e387cf9f31b47f269200c37923f2a22895ea9e1b3038d") },
                {  4125000, uint256S("0xd3d7789f5a7395dc64429a1cc92c6509b859874d3bc90c0e94ba5c6f21e790fe") },
                {  4150000, uint256S("0x9cb9dc12432a8de7c44475ea7adcf1e7652fcb8b13fc147c161533e604bebdea") },
                {  4175000, uint256S("0x9cfe718f58cdbd837438f33f6877eba7e3d8e7f144846f15adb65da82b13470f") },
                {  4200000, uint256S("0xf910168a527bc6b60a9b6f846cf4fdc06241f8473d02f58f89ae9107d7d9ccb7") },
                {  4225000, uint256S("0x4404613330486bfb249b94fd9149b0009820827f6e35e043b72862eeb5d5bb87") },
                {  4250000, uint256S("0x7370edf7cc81d1e05b91840082cfffa5dc4585de0c4279666e486b437f083e68") },
                {  4275000, uint256S("0x1506bf09749d0bbf603b199642faa0757058036f049c8d04cb2bbf5bc84f916d") },
                {  4300000, uint256S("0x62b0c0bcbd21dfce5a3b22ce573b21c4dff07cca9f1840e735082bae326768f5") },
                {  4325000, uint256S("0xdd65a2fc4cc7874581552dec1176eda31bb704a6fb37d893bb163bf4460ced39") },
                {  4350000, uint256S("0x59aa01eb2c8e209adb76033553ebc6555bbaae4cf94e8bb30495dd851473b36c") },
                {  4375000, uint256S("0xbd5eb2301aad814cfe9be3690462572eb6221a9b2c62349ef6a8e8dba90d3153") },
                {  4400000, uint256S("0xffd30afbe6d2607e2ef55361b71e876b67a66d672edfcbc548fcdb94cab7382e") },
                {  4425000, uint256S("0x979b2efb62f114480b403979760ebae74545252db81288a5920f7924f6e55d3b") },
                {  4450000, uint256S("0x78521ad5a1bc3ed9c968e695f37806f434ccb0480eeb3522c28e8c27010a0d50") },
                {  4475000, uint256S("0x29450ca50f5f5aab43a587a873242d1b5a5ed455f018b54a59645272c3bff328") },
                {  4500000, uint256S("0xb31009a421a83da474226827143fd7159ebdc3d632de31472382726c304b1129") },
                {  4525000, uint256S("0x39a9aa6fa1733f9897502326058ac68e11969516a27c8629f4c7d3499d7015d2") },
                {  4550000, uint256S("0x3dbd514d6bff37343cb6ace8a274ac1f1356fcb669cfb32a2d9b2883b0099b01") },
                {  4575000, uint256S("0xe2eb454b668691a499aeea0ddb66827d5f5deadc2fd99943ec3f0367f78dcee7") },
                {  4600000, uint256S("0x8a0bff48a23f10667f63b199ae52385e8ec265ed5bb219e2fca7dfb470e80dde") },
                {  4625000, uint256S("0x7dc84015d6cffbcf7c015042ee438f3abeb1f584273c4a0d3f2337d14b231b75") },
                {  4650000, uint256S("0x08e3887c040e9cb97694d5ecc96819bbbf160a34e6c68d440aa44d791dedf8aa") },
                {  4675000, uint256S("0x67b5a0216eb4467d8742d61f3fd85987c3a6755ff5cda4e14eb1f167356db22c") },
                {  4700000, uint256S("0x10a3f86689604777d3000c7a206c84ad0ae92789478a2881d3c410d51465a027") },
                {  4725000, uint256S("0x5a24f12d775c41a7d523a3d8580e64c17dcdb0c1fcebc2886d736cb82040a68a") },
                {  4750000, uint256S("0x3b1428aca1be993f83e2054c1279e77bc83783cc4d704fab6ceba60a2ffe8eaa") },
                {  4775000, uint256S("0x735ec8424f995d230273425443b54a5a274bf245140392a49654383cb1a2d711") },
                {  4800000, uint256S("0x99c4d45d03926c5e3c38af777041a41c6d64cc687b0917b2ac8d57eb2df130c0") },
                {  4825000, uint256S("0x2c27c66bdbd6227404cfbb9fe7a8a63e17ed183179905d0b8f6a7ae78817757e") },
                {  4850000, uint256S("0xdd6198c9c2b3af25590f5b78a18c2dee95169d85d87baa2aab4d902b4ef03d3a") },
                {  4875000, uint256S("0x0dc2dbcfe66f8327fa70cd1926d87888fb1501763f77eb032d7b401b33f80a52") },
                {  4900000, uint256S("0x3532b44ebb1a6414ba123dddda1606ae01803c39cc50139dc5e8fa9f778a196a") },
                {  4925000, uint256S("0x313c742a77f15f49c8292c51a9d8f381cd4df8a41361bc5bfbb23bcdbb85359d") },
                {  4950000, uint256S("0xd65d02c6b94a68067349147add33486c26c5ea8e5e20471a64294e7a1ffad05e") },
                {  4975000, uint256S("0x85bba08291fa5d39ed7770484f9cdc464be7ca5530e05c1fddd23872725a049f") },
                {  5000000, uint256S("0xf1fe3a0431643e5959da55bf385f8c6bd568fc279ce8fbac2d9610bb4dfc8b4f") },
                {  5025000, uint256S("0x37979b5bb96d489c72d7d05144f1f1ef2efdca1020f5fa3227cbbfdb3e6af562") },
                {  5050000, uint256S("0xdb00c1dac4357d4f235f4952b876b1ecc2f27a5d5959782b79af1ce993941af3") },
                {  5075000, uint256S("0x8fcb7f7f181feebcabc5faa0ef27e8e02f874a79a38bc1c38e90198bbab93082") },
                {  5100000, uint256S("0x7b67b3c786e00e0de3c5e9789b61ee8374fb34f58e1415c1b232ec12211bace8") },
                {  5125000, uint256S("0x05adfa15c4a4f6d96e4ddd3b11d235e4710e000ec06aed8d1288c96670ee9289") },
                {  5150000, uint256S("0xd495e7a4c5353f37b80f8983b5c160aa3654acabdedd3e7f9c2b4c01f8872a22") },
                {  5175000, uint256S("0x25e7522d5750a4c7411dddefd352ef118266578b7f686ed9cc675a801640b366") },
                {  5200000, uint256S("0x8b2b1424720055930cc4eb3bee0083a2402d3b84630b04bf992372f19f1030db") },
                {  5225000, uint256S("0x095da011a4f8307729b915db35fd9891595ef5c21333238d9fb3e3552dd2a298") },
                {  5250000, uint256S("0x6d1f0871d4d820d6e6cbc582abe18fda059c21af24ed145f2225a4b28451fe8d") },
                {  5275000, uint256S("0x800541323cfc809ac8f941bcc221db9e4c3619b593fc91517d20e21ac4d521bb") },
                {  5300000, uint256S("0x9fbc8dc6a97bdd746f87fa4c8d6ac201f582418ea0246e387dda1210a55253e1") },
                {  5325000, uint256S("0x0f2eba1da8fc059b48f07f66140c5ab9c135bbd1875c936259cc86c875ac3801") },
                {  5350000, uint256S("0x6c66361979cbe005fc9c3172de7dc98ad46980d9f6fdb67a8377d62c26618631") },
                {  5375000, uint256S("0x867f07777afa5de940d65da4f9aff0bf75394d63ea6da97ebb95c66d8161a872") },
                {  5400000, uint256S("0x3bdf71627734109d187f3e346b2981b55d97f2d0a2e8935fce062a9499dcf5d0") },
                {  5425000, uint256S("0xc2dfe2d14ab9eea6b3b25d7b733f958616ccb76bfabbc2277f081d80708b8983") },
                {  5450000, uint256S("0x312385bed904dbae6affbc4ba75428116c9197ca525c6289e665d8b56fe12a77") },
                {  5475000, uint256S("0xa4e89c395823eaafd7dfa546751584f444c83446ec8772691922d7c78ac6e6b4") },
                {  5500000, uint256S("0xf013bfa25745c286ec59d1d6e5af5f494a36c989a53f37c8f542c6617dad0b73") },
                {  5525000, uint256S("0xe7db613c916682d879a48128dad2d9b4fcb4c8d938a3269d3ed87d9c710b4483") },
            }
        };

        m_assumeutxo_data = MapAssumeutxo{
         // TODO to be specified in a future patch.
        };

        chainTxData = ChainTxData{
            // Data as of block 3125be5493e80431952593cce42b160019671108103735509238830939e1c9a3 (height 650000).
            1426450258,
            1,
            1,
        };
    }
};

/**
 * Testnet (v3): public test network which is reset from time to time.
 */
class CTestNetParams : public CChainParams {
public:
    CTestNetParams() {
        strNetworkID = CBaseChainParams::TESTNET;
        consensus.signet_blocks = false;
        consensus.BIP34Height = 339994;
        consensus.BIP34Hash = uint256S("000000000000000237f50af4cfe8924e8693abc5bd8ae5abb95bc6d230f5953f");
        consensus.powLimit = uint256S("0000ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff");
        consensus.bnInitialHashTarget = uint256S("0000000000ffffffffffffffffffffffffffffffffffffffffffffffffffffff"); // ~arith_uint256(0) >> 40;

        consensus.nTargetTimespan = 7 * 24 * 60 * 60;  // one week
        consensus.nStakeTargetSpacing = 10 * 60;  // 10-minute block spacing
        consensus.nTargetSpacingWorkMax = 12 * consensus.nStakeTargetSpacing; // 2-hour
        consensus.nPowTargetSpacing = consensus.nStakeTargetSpacing;
        consensus.nStakeMinAge = 60 * 60 * 24; // test net min age is 1 day
        consensus.nStakeMaxAge = 60 * 60 * 24 * 90;
        consensus.nModifierInterval = 60 * 20; // Modifier interval: time to elapse before new modifier is computed
        consensus.nCoinbaseMaturity = 60;

        consensus.fPowAllowMinDifficultyBlocks = true;
        consensus.fPowNoRetargeting = false;
        consensus.nRuleChangeActivationThreshold = 1512; // 75% for testchains
        consensus.nMinerConfirmationWindow = 2016; // nPowTargetTimespan / nPowTargetSpacing

        consensus.SegwitHeight = 394215;

        consensus.nMinimumChainWork = uint256S("0x0000000000000000000000000000000000000000000000000000000000000000");
        consensus.defaultAssumeValid = uint256S("0x0000000000000000000000000000000000000000000000000000000000000000");

        pchMessageStart[0] = 0xbd;
        pchMessageStart[1] = 0xa5;
        pchMessageStart[2] = 0xd3;
        pchMessageStart[3] = 0xa7;
        nDefaultPort = 27099;
        nPruneAfterHeight = 1000;
        m_assumed_blockchain_size = 1;

        genesis = CreateGenesisBlock(1426450258, 1426450258, 224610, 0x1f00ffff, 1, 0);
        consensus.hashGenesisBlock = genesis.GetHash();
        assert(consensus.hashGenesisBlock == uint256S("0x0000373f620a91549f65fe8c9938910e60a486d72b72376b8fad424c1762cce4"));
        assert(genesis.hashMerkleRoot == uint256S("0x6e8089863e3811437cca6029c8eb113e0ddec4cb553e7cfdf8944c964cf86832"));

        vFixedSeeds.clear();
        vSeeds.clear();
        // nodes with support for servicebits filtering should be at the top

        base58Prefixes[PUBKEY_ADDRESS] = std::vector<unsigned char>(1,111);
        base58Prefixes[SCRIPT_ADDRESS] = std::vector<unsigned char>(1,196);
        base58Prefixes[SECRET_KEY] =     std::vector<unsigned char>(1,239);
        base58Prefixes[EXT_PUBLIC_KEY] = {0x04, 0x35, 0x87, 0xCF};
        base58Prefixes[EXT_SECRET_KEY] = {0x04, 0x35, 0x83, 0x94};

        // human readable prefix to bench32 address
        bech32_hrp = "tpc";

        vFixedSeeds = std::vector<uint8_t>(std::begin(chainparams_seed_test), std::end(chainparams_seed_test));

        fMiningRequiresPeers = true;
        fDefaultConsistencyChecks = false;
        fRequireStandard = false;
        m_is_test_chain = true;
        m_is_mockable_chain = false;

        checkpointData = {
            {
                {     0, genesis.GetHash()                                                         },
            }
        };

        m_assumeutxo_data = MapAssumeutxo{
            // TODO to be specified in a future patch.
        };

        chainTxData = ChainTxData{
            // Data as of block a40f64181ee4a3bedda2eae0107d9da0e049fe285b6e6e2a7f1f11697f22c7ed (height 500000)
            1664282408, // * UNIX timestamp of last known number of transactions
            980877,     // * total number of transactions between genesis and that timestamp

                        //   (the tx=... number in the SetBestChain debug.log lines)
            0.003082068 // * estimated number of transactions per second after that timestamp
                        //   980877/(1664282408-1346029522) = 0.003082068

        };
       consensus.signet_challenge.clear();
    }
};

/**
 * Signet: test network with an additional consensus parameter (see BIP325).
 */
class SigNetParams : public CChainParams {
public:
    explicit SigNetParams(const SigNetOptions& options)
    {
        std::vector<uint8_t> bin;
        vSeeds.clear();

        if (!options.challenge) {
            bin = ParseHex("512103ad5e0edad18cb1f0fc0d28a3d4f1f3e445640337489abb10404f2d1e086be430210359ef5021964fe22d6f8e05b2463c9540ce96883fe3b278760f048f5189f2e6c452ae");
            vSeeds.emplace_back("seed.signet.bitcoin.sprovoost.nl.");

            // Hardcoded nodes can be removed once there are more DNS seeds
            vSeeds.emplace_back("178.128.221.177");
            vSeeds.emplace_back("v7ajjeirttkbnt32wpy3c6w3emwnfr3fkla7hpxcfokr3ysd3kqtzmqd.onion:38333");

            consensus.nMinimumChainWork = uint256S("0x000000000000000000000000000000000000000000000000000001899d8142b0");
            consensus.defaultAssumeValid = uint256S("0x0000004429ef154f7e00b4f6b46bfbe2d2678ecd351d95bbfca437ab9a5b84ec"); // 138000
            m_assumed_blockchain_size = 1;
            m_assumed_chain_state_size = 0;
            chainTxData = ChainTxData{
                // Data from RPC: getchaintxstats 4096 0000004429ef154f7e00b4f6b46bfbe2d2678ecd351d95bbfca437ab9a5b84ec
                .nTime    = 1681127428,
                .nTxCount = 2226359,
                .dTxRate  = 0.006424463050600656,
            };
        } else {
            bin = *options.challenge;
            consensus.nMinimumChainWork = uint256{};
            consensus.defaultAssumeValid = uint256{};
            m_assumed_blockchain_size = 0;
            m_assumed_chain_state_size = 0;
            chainTxData = ChainTxData{
                0,
                0,
                0,
            };
            LogPrintf("Signet with challenge %s\n", HexStr(bin));
        }

        if (options.seeds) {
            vSeeds = *options.seeds;
        }

        strNetworkID = CBaseChainParams::SIGNET;
        consensus.signet_blocks = true;
        consensus.signet_challenge.assign(bin.begin(), bin.end());
        //consensus.nSubsidyHalvingInterval = 210000;
        consensus.BIP34Height = 1;
        consensus.BIP34Hash = uint256{};
        consensus.BIP65Height = 1;
        consensus.BIP66Height = 1;
        consensus.CSVHeight = 1;
        consensus.SegwitHeight = 1;
        consensus.nTargetTimespan = 7 * 24 * 60 * 60; // two weeks
        consensus.nPowTargetSpacing = 10 * 60;
        consensus.fPowAllowMinDifficultyBlocks = false;
        consensus.fPowNoRetargeting = false;
        consensus.nRuleChangeActivationThreshold = 1815; // 90% of 2016
        consensus.nMinerConfirmationWindow = 2016; // nPowTargetTimespan / nPowTargetSpacing
        consensus.MinBIP9WarningHeight = 0;
        consensus.powLimit = uint256S("00000377ae000000000000000000000000000000000000000000000000000000");
/*
        consensus.vDeployments[Consensus::DEPLOYMENT_TESTDUMMY].bit = 28;
        consensus.vDeployments[Consensus::DEPLOYMENT_TESTDUMMY].nStartTime = Consensus::BIP9Deployment::NEVER_ACTIVE;
        consensus.vDeployments[Consensus::DEPLOYMENT_TESTDUMMY].nTimeout = Consensus::BIP9Deployment::NO_TIMEOUT;
        consensus.vDeployments[Consensus::DEPLOYMENT_TESTDUMMY].min_activation_height = 0; // No activation delay

        // Activation of Taproot (BIPs 340-342)
        consensus.vDeployments[Consensus::DEPLOYMENT_TAPROOT].bit = 2;
        consensus.vDeployments[Consensus::DEPLOYMENT_TAPROOT].nStartTime = Consensus::BIP9Deployment::ALWAYS_ACTIVE;
        consensus.vDeployments[Consensus::DEPLOYMENT_TAPROOT].nTimeout = Consensus::BIP9Deployment::NO_TIMEOUT;
        consensus.vDeployments[Consensus::DEPLOYMENT_TAPROOT].min_activation_height = 0; // No activation delay
*/
        // message start is defined as the first 4 bytes of the sha256d of the block script
        HashWriter h{};
        h << consensus.signet_challenge;
        uint256 hash = h.GetHash();
        memcpy(pchMessageStart, hash.begin(), 4);

        nDefaultPort = 38333;
        nPruneAfterHeight = 1000;

        genesis = CreateGenesisBlock(1345083810, 1345090000, 122894938, 0x1d0fffff, 1, 0);
        consensus.hashGenesisBlock = genesis.GetHash();
        //assert(consensus.hashGenesisBlock == uint256S("0x00000001f757bb737f6596503e17cd17b0658ce630cc727c0cca81aec47c9f06"));
        //assert(genesis.hashMerkleRoot == uint256S("0x3c2d8f85fab4d17aac558cc648a1a58acff0de6deb890c29985690052c5993c2"));

        vFixedSeeds.clear();

        base58Prefixes[PUBKEY_ADDRESS] = std::vector<unsigned char>(1,111);
        base58Prefixes[SCRIPT_ADDRESS] = std::vector<unsigned char>(1,196);
        base58Prefixes[SECRET_KEY] =     std::vector<unsigned char>(1,239);
        base58Prefixes[EXT_PUBLIC_KEY] = {0x04, 0x35, 0x87, 0xCF};
        base58Prefixes[EXT_SECRET_KEY] = {0x04, 0x35, 0x83, 0x94};

        bech32_hrp = "tb";

        fDefaultConsistencyChecks = false;
        fRequireStandard = true;
        m_is_test_chain = true;
        m_is_mockable_chain = false;
    }
};

/**
 * Regression test: intended for private networks only. Has minimal difficulty to ensure that
 * blocks can be found instantly.
 */
class CRegTestParams : public CChainParams
{
public:
    explicit CRegTestParams(const RegTestOptions& opts)
    {
        strNetworkID =  CBaseChainParams::REGTEST;
        consensus.signet_blocks = false;
        consensus.signet_challenge.clear();
        //consensus.nSubsidyHalvingInterval = 150;
        consensus.BIP34Height = 1; // Always active unless overridden
        consensus.BIP34Hash = uint256();
        consensus.BIP65Height = 1;  // Always active unless overridden
        consensus.BIP66Height = 1;  // Always active unless overridden
        consensus.CSVHeight = 1;    // Always active unless overridden
        consensus.SegwitHeight = 0; // Always active unless overridden
        consensus.MinBIP9WarningHeight = 0;
        consensus.powLimit = uint256S("7fffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff");
        consensus.nTargetTimespan = 7 * 24 * 60 * 60; // two weeks
        consensus.nPowTargetSpacing = 10 * 60;
        consensus.fPowAllowMinDifficultyBlocks = true;
        consensus.fPowNoRetargeting = true;
        consensus.nRuleChangeActivationThreshold = 108; // 75% for testchains
        consensus.nMinerConfirmationWindow = 144; // Faster than normal for regtest (144 instead of 2016)

        consensus.vDeployments[Consensus::DEPLOYMENT_TESTDUMMY].bit = 28;
        consensus.vDeployments[Consensus::DEPLOYMENT_TESTDUMMY].nStartTime = 0;
        consensus.vDeployments[Consensus::DEPLOYMENT_TESTDUMMY].nTimeout = Consensus::BIP9Deployment::NO_TIMEOUT;
        consensus.vDeployments[Consensus::DEPLOYMENT_TESTDUMMY].min_activation_height = 0; // No activation delay

        consensus.vDeployments[Consensus::DEPLOYMENT_TAPROOT].bit = 2;
        consensus.vDeployments[Consensus::DEPLOYMENT_TAPROOT].nStartTime = Consensus::BIP9Deployment::ALWAYS_ACTIVE;
        consensus.vDeployments[Consensus::DEPLOYMENT_TAPROOT].nTimeout = Consensus::BIP9Deployment::NO_TIMEOUT;
        consensus.vDeployments[Consensus::DEPLOYMENT_TAPROOT].min_activation_height = 0; // No activation delay

        consensus.nMinimumChainWork = uint256{};
        consensus.defaultAssumeValid = uint256{};

        pchMessageStart[0] = 0xf2;
        pchMessageStart[1] = 0xa9;
        pchMessageStart[2] = 0xb7;
        pchMessageStart[3] = 0xca;
        nDefaultPort = 18445;
        nPruneAfterHeight = opts.fastprune ? 100 : 1000;
        m_assumed_blockchain_size = 0;
        m_assumed_chain_state_size = 0;

        for (const auto& [dep, height] : opts.activation_heights) {
            switch (dep) {
            case Consensus::BuriedDeployment::DEPLOYMENT_SEGWIT:
                consensus.SegwitHeight = int{height};
                break;
            case Consensus::BuriedDeployment::DEPLOYMENT_HEIGHTINCB:
                consensus.BIP34Height = int{height};
                break;
            case Consensus::BuriedDeployment::DEPLOYMENT_DERSIG:
                consensus.BIP66Height = int{height};
                break;
            case Consensus::BuriedDeployment::DEPLOYMENT_CLTV:
                consensus.BIP65Height = int{height};
                break;
            case Consensus::BuriedDeployment::DEPLOYMENT_CSV:
                consensus.CSVHeight = int{height};
                break;
            }
        }

        for (const auto& [deployment_pos, version_bits_params] : opts.version_bits_parameters) {
            consensus.vDeployments[deployment_pos].nStartTime = version_bits_params.start_time;
            consensus.vDeployments[deployment_pos].nTimeout = version_bits_params.timeout;
            consensus.vDeployments[deployment_pos].min_activation_height = version_bits_params.min_activation_height;
        }

        genesis = CreateGenesisBlock(1426450258, 1426450258, 1, 0x207fffff, 1, 0);
        consensus.hashGenesisBlock = genesis.GetHash();
        assert(consensus.hashGenesisBlock == uint256S("0x57c1442bbbb865ce8d3ac300e77cc8d584e8267e4670204235f07fdcb9554531"));
        assert(genesis.hashMerkleRoot == uint256S("0x6e8089863e3811437cca6029c8eb113e0ddec4cb553e7cfdf8944c964cf86832"));


        vFixedSeeds.clear(); //!< Regtest mode doesn't have any fixed seeds.
        vSeeds.clear();
        vSeeds.emplace_back("dummySeed.invalid.");

        fDefaultConsistencyChecks = true;
        fRequireStandard = true;
        m_is_test_chain = true;
        m_is_mockable_chain = true;

        checkpointData = {
            {
                {0, uint256S("0f9188f13cb7b2c71f2a335e3a4fc328bf5beb436012afca590b1a11466e2206")},
            }
        };

        m_assumeutxo_data = MapAssumeutxo{
            {
                110,
                {AssumeutxoHash{uint256S("0x1ebbf5850204c0bdb15bf030f47c7fe91d45c44c712697e4509ba67adb01c618")}, 110},
            },
            {
                200,
                {AssumeutxoHash{uint256S("0x51c8d11d8b5c1de51543c579736e786aa2736206d1e11e627568029ce092cf62")}, 200},
            },
        };

        chainTxData = ChainTxData{
            0,
            0,
            0
        };

        base58Prefixes[PUBKEY_ADDRESS] = std::vector<unsigned char>(1,111);
        base58Prefixes[SCRIPT_ADDRESS] = std::vector<unsigned char>(1,196);
        base58Prefixes[SECRET_KEY] =     std::vector<unsigned char>(1,239);
        base58Prefixes[EXT_PUBLIC_KEY] = {0x04, 0x35, 0x87, 0xCF};
        base58Prefixes[EXT_SECRET_KEY] = {0x04, 0x35, 0x83, 0x94};

        bech32_hrp = "bcrt";
    }
};

std::unique_ptr<const CChainParams> CChainParams::SigNet(const SigNetOptions& options)
{
    return std::make_unique<const SigNetParams>(options);
}

std::unique_ptr<const CChainParams> CChainParams::RegTest(const RegTestOptions& options)
{
    return std::make_unique<const CRegTestParams>(options);
}

std::unique_ptr<const CChainParams> CChainParams::Main()
{
    return std::make_unique<const CMainParams>();
}

std::unique_ptr<const CChainParams> CChainParams::TestNet()
{
    return std::make_unique<const CTestNetParams>();
}
