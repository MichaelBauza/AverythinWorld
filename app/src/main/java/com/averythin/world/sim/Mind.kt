package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.abs
import kotlin.math.pow

enum class Quirk(val label: String, val desc: String) {
    SUNNY("Sunny", "Sees the bright side of things. Mood +8."),
    GLOOMY("Gloomy", "Expects the worst. Mood -8."),
    CHATTERBOX("Chatterbox", "Needs company often and enjoys talks more."),
    LONER("Loner", "Needs little company; crowds wear them down."),
    GLUTTON("Glutton", "Gets hungry faster and loves a good meal."),
    WORKHORSE("Workhorse", "Works 20% faster and likes to keep busy."),
    IDLER("Idler", "Works 20% slower and gets bored quickly."),
    NIGHT_OWL("Night owl", "Sleeps by day and enjoys the quiet night."),
    THIN_SKINNED("Thin-skinned", "Feels bad things 40% harder."),
    THICK_SKINNED("Thick-skinned", "Bad things hurt 40% less."),
    KIND("Kind", "Compliments, comforts and speaks well of others."),
    ABRASIVE("Abrasive", "Blunt; insults people and speaks ill of them."),
    NATURE_LOVER("Nature lover", "Happy among trees; rain doesn't bother them."),
    HATES_RAIN("Hates rain", "Getting wet ruins their day."),
    QUICK_LEARNER("Quick learner", "Learns skills 50% faster."),
    ROMANTIC("Romantic", "Falls for people easily."),
    NEAT_FREAK("Hates mess", "Dirt, blood and spills on the floor wear on them badly. Cleans without being asked."),
    SLOB("Slob", "Hardly notices a mess, and rarely tidies up.");

    companion object {
        val conflicts = listOf(
            SUNNY to GLOOMY, CHATTERBOX to LONER, WORKHORSE to IDLER,
            THIN_SKINNED to THICK_SKINNED, KIND to ABRASIVE, NATURE_LOVER to HATES_RAIN, NEAT_FREAK to SLOB
        )
        fun clash(a: Quirk, b: Quirk): Boolean =
            conflicts.any { (x, y) -> (x == a && y == b) || (x == b && y == a) }
    }
}

/** Five personality sliders, each -1..1, plus quirks. */
class Personality(
    val openness: Float,
    val conscientiousness: Float,
    val extraversion: Float,
    val agreeableness: Float,
    val neuroticism: Float,
    val quirks: List<Quirk>
) : Serializable {
    fun has(q: Quirk): Boolean = q in quirks

    companion object { private const val serialVersionUID = 1L }
}

/** Every remembered event. mood = base mood effect, opinion = effect on the opinion of [who]. */
enum class MemoryKind(
    val text: String,
    val thought: String,
    val mood: Float,
    val emotion: Emotion,
    val halfLifeHours: Float,
    val maxStack: Int,
    val opinion: Float = 0f,
    val social: Boolean = false
) {
    ATE_MEAL("Ate stored berries", "Berries again. They fill you up.", 2f, Emotion.JOY, 6f, 1),
    ATE_COOKED("Ate a cooked meal", "That stew hit the spot.", 5f, Emotion.JOY, 8f, 1),
    ATE_FINE("Ate a fine meal", "That was a really fine meal.", 9f, Emotion.JOY, 10f, 1),
    ATE_AT_TABLE("Ate at a table", "It's nice to sit at a table to eat.", 3f, Emotion.JOY, 8f, 1),
    SLEPT_IN_BED("Slept in a bed", "A real bed makes all the difference.", 3f, Emotion.JOY, 14f, 1),
    SLEPT_OWN_ROOM("Slept in my own bedroom", "I love having a room of my own.", 6f, Emotion.JOY, 16f, 1),
    SLEPT_SHARED("Slept in a shared room", "Hard to sleep with everyone snoring.", -2f, Emotion.STRESS, 14f, 1),
    SLEPT_FLOOR("Slept on a hard floor", "That floor was hard as rock.", -3f, Emotion.SADNESS, 14f, 1),
    NICE_ROOM("Spent time in a {what} room", "This room is {what}. I like it here.", 3f, Emotion.JOY, 6f, 1),
    AWFUL_ROOM("Spent time in an awful room", "This room is depressing.", -3f, Emotion.SADNESS, 6f, 1),
    CRAMPED("Felt cramped indoors", "This room is so cramped.", -3f, Emotion.STRESS, 6f, 1),
    BUILT_SOMETHING("Built a {what}", "I built that {what} with my own hands.", 3f, Emotion.JOY, 12f, 2),
    SHELTERED("Stayed dry indoors", "Listen to that rain. Glad I'm inside.", 2f, Emotion.JOY, 4f, 1),
    ATE_RAW("Ate berries off the bush", "Berries again. Better than nothing.", 1f, Emotion.JOY, 4f, 1),
    SLEPT_GROUND("Slept on the bare ground", "My back aches from sleeping on the ground.", -6f, Emotion.SADNESS, 14f, 1),
    SLEPT_BY_FIRE("Slept by the warm fire", "I slept well by the fire.", 3f, Emotion.JOY, 12f, 1),
    WOKEN_UP("Was woken up early", "Why did I have to get up so early?", -3f, Emotion.ANGER, 6f, 1),
    SOAKED("Got soaked in the rain", "I'm soaked through.", -5f, Emotion.SADNESS, 5f, 1),
    ENJOYED_RAIN("Enjoyed the rain", "I love the smell of rain.", 4f, Emotion.JOY, 5f, 1),
    STORM_SCARE("Frightened by the storm", "That thunder scared me half to death.", -6f, Emotion.FEAR, 4f, 1),
    SUNRISE("Watched a beautiful sunrise", "What a sunrise this morning.", 5f, Emotion.JOY, 10f, 1),
    DARK_ALONE("Alone in the dark, far from camp", "It's so dark out here. I don't like it.", -5f, Emotion.FEAR, 3f, 1),
    FIRST_SNOW("Saw the first snow", "Snow! Everything looks new.", 6f, Emotion.JOY, 24f, 1),
    FIRE_OUT("The campfire went out", "The fire's gone out. We need wood.", -4f, Emotion.SADNESS, 6f, 1),
    WASHED("Washed in the water", "I feel clean again.", 2f, Emotion.JOY, 6f, 1),
    AMONG_TREES("Enjoyed being among the trees", "I feel at home among the trees.", 3f, Emotion.JOY, 6f, 1),
    QUIET_NIGHT("Enjoyed the quiet night", "The night is so peaceful.", 3f, Emotion.JOY, 8f, 1),
    CROWDED("Felt crowded", "Too many people. I need some space.", -3f, Emotion.STRESS, 2f, 1),
    GOOD_WORK("Did satisfying work", "I love this kind of work.", 2f, Emotion.JOY, 4f, 1),
    EXPLORED("Found a new corner of the land", "I found a place I'd never seen.", 3f, Emotion.JOY, 8f, 2),
    LEVEL_UP("Got better at {what}", "I'm getting good at {what}.", 5f, Emotion.JOY, 12f, 2),
    LEARNED_BASICS("Learned the basics of {what}", "I'm starting to get the hang of {what}.", 6f, Emotion.JOY, 18f, 2),
    AMBITION_DONE("Achieved a life goal: {what}", "I did it. I really did it.", 20f, Emotion.JOY, 120f, 1),

    NICE_CHAT("Had a nice chat with {who}", "{who} is good company.", 4f, Emotion.JOY, 8f, 3, 4f, true),
    DEEP_TALK("Had a deep talk with {who}", "{who} really understands me.", 7f, Emotion.JOY, 16f, 2, 8f, true),
    LAUGHED("Laughed at {who}'s joke", "{who} is so funny.", 5f, Emotion.JOY, 8f, 3, 5f, true),
    JOKE_FLOPPED("{who} didn't laugh at my joke", "Tough crowd. {who} didn't even smile.", -2f, Emotion.SADNESS, 6f, 2, -2f, true),
    GOT_TIPS("Learned a trick from {who}", "{who} showed me a good trick.", 3f, Emotion.JOY, 10f, 2, 4f, true),
    GAVE_TIPS("Taught {who} something", "I like helping {who} learn.", 3f, Emotion.JOY, 10f, 2, 3f, true),
    COMPLIMENTED("{who} complimented me", "{who} said something really nice to me.", 6f, Emotion.JOY, 12f, 2, 10f, true),
    COMFORTED("{who} comforted me", "{who} was there for me.", 8f, Emotion.JOY, 16f, 1, 14f, true),
    INSULTED("{who} insulted me", "I can't believe what {who} said to me.", -9f, Emotion.ANGER, 18f, 3, -8f, true),
    ARGUED("Argued with {who}", "{who} is impossible.", -7f, Emotion.ANGER, 12f, 2, -6f, true),
    REBUFFED("{who} brushed me off", "{who} didn't want to talk to me.", -4f, Emotion.SADNESS, 8f, 2, -5f, true),
    FLIRTED("Flirted with {who}", "I think {who} likes me.", 6f, Emotion.JOY, 12f, 2, 8f, true),
    REJECTED("{who} turned me down", "{who} doesn't feel the same way.", -10f, Emotion.SADNESS, 36f, 1, -6f, true),
    FELL_IN_LOVE("Fell in love with {who}", "I can't stop thinking about {who}.", 15f, Emotion.JOY, 96f, 1, 25f, true),
    HEARD_PRAISE("Heard good things about {who}", "People say {who} is a good sort.", 0f, Emotion.JOY, 24f, 3, 6f, true),
    HEARD_BAD("Heard bad things about {who}", "I've heard things about {who}.", 0f, Emotion.ANGER, 24f, 3, -6f, true),
    NEW_FRIEND("Became friends with {who}", "I'm glad {who} and I are friends.", 6f, Emotion.JOY, 48f, 2, 0f, true),
    NEW_RIVAL("Fell out with {who}", "I can't stand {who}.", -5f, Emotion.ANGER, 48f, 2, 0f, true),
    OPENED_UP("{who} opened up to me", "{who} trusted me with something personal.", 3f, Emotion.JOY, 24f, 2, 5f, true),
    SHARED_PAST("Reminisced with {who}", "{who} and I go way back.", 4f, Emotion.JOY, 24f, 2, 4f, true),
    SAD_MEMORY("Remembered {what}", "I still think about {what}.", -3f, Emotion.SADNESS, 8f, 2),
    GRIM_NEWS("Learned that {what}", "I can't believe {what}.", -12f, Emotion.SADNESS, 96f, 2),
    WORE_FINE("Wore fine clothes", "I feel good in these clothes.", 4f, Emotion.JOY, 10f, 1),
    NOTHING_TO_WEAR("Had nothing proper to wear", "I have nothing decent to wear.", -5f, Emotion.SADNESS, 10f, 1),
    MADE_FINE("Made {what}", "I'm proud of that {what}.", 7f, Emotion.JOY, 24f, 2),
    MADE_POORLY("Made {what}", "That {what} came out badly. How embarrassing.", -4f, Emotion.SADNESS, 10f, 2),
    PLAYED_TOY("Played with the {what}", "Playing is the best part of the day.", 5f, Emotion.JOY, 6f, 2),
    FESTIVAL("Celebrated the {what}", "The {what} was a wonderful night. We should do that more often.", 11f, Emotion.JOY, 72f, 2),
    DANCED("Danced at the {what}", "I danced until my feet ached, and loved it.", 6f, Emotion.JOY, 36f, 1),
    MISSED_FESTIVAL("Missed the {what}", "I missed the {what} and everyone is still talking about it.", -4f, Emotion.SADNESS, 24f, 1),
    HUGGED("{who} hugged me", "A hug from {who} was just what I needed.", 7f, Emotion.JOY, 16f, 2, 6f, true),
    SHARED_FOOD("{who} shared food with me", "{who} gave me food when I needed it.", 6f, Emotion.JOY, 24f, 2, 9f, true),
    GAVE_FOOD("Shared food with {who}", "It felt good to share with {who}.", 3f, Emotion.JOY, 12f, 1, 3f, true),
    GOT_GIFT("{who} gave me {what}", "{who} gave me {what}. That was thoughtful.", 9f, Emotion.JOY, 48f, 2, 10f, true),
    GAVE_GIFT("Gave {who} {what}", "I hope {who} likes the {what}.", 4f, Emotion.JOY, 24f, 2, 3f, true),
    TRADED("Traded with {who}", "A fair swap with {who}.", 3f, Emotion.JOY, 16f, 2, 3f, true),
    STOLEN_FROM("{who} stole from me", "{who} is a thief. I won't forget it.", -10f, Emotion.ANGER, 96f, 2, -25f, true),
    CAUGHT_THIEVING("{who} caught me stealing", "I was caught stealing. How shameful.", -6f, Emotion.STRESS, 48f, 1, -10f, true),
    MISSING_ITEM("Found my {what} missing", "My {what} is gone. Someone took it.", -5f, Emotion.STRESS, 24f, 1),
    APOLOGISED("{who} apologised to me", "{who} said sorry, and meant it.", 6f, Emotion.JOY, 24f, 2, 10f, true),
    ROUGHHOUSED("Wrestled with {who} for fun", "Wrestling with {who} was a laugh.", 6f, Emotion.JOY, 14f, 2, 4f, true),
    PRANK_LAUGHED("{who} pulled a prank on me", "{who} got me good. I had to laugh.", 4f, Emotion.JOY, 12f, 2, 3f, true),
    PRANK_ANGRY("{who} pulled a prank on me", "{who} made a fool of me.", -5f, Emotion.ANGER, 18f, 2, -8f, true),
    PLAYED_PRANK("Pulled a prank on {who}", "That prank on {who} was perfect.", 4f, Emotion.JOY, 10f, 1, 0f, true),
    PETTED_ANIMAL("Petted the {what}", "Animals are good company.", 5f, Emotion.JOY, 8f, 2),
    FED_ANIMAL("Fed the {what}", "The {what} took the food from my hand.", 4f, Emotion.JOY, 8f, 2),
    PLAYED_ANIMAL("Played with the {what}", "Playing with the {what} was the best part of the day.", 7f, Emotion.JOY, 10f, 2),
    PET_COMPANY("Had {what} nearby", "It's nice to have {what} around.", 3f, Emotion.JOY, 20f, 1),
    BITTEN("Was bitten by a {what}", "That {what} bit me. Ow.", -7f, Emotion.STRESS, 24f, 1),
    BEFRIENDED("Befriended the {what}", "The {what} trusts me now.", 10f, Emotion.JOY, 72f, 2),
    PET_LOST("Lost {what}", "I miss {what}.", -12f, Emotion.SADNESS, 120f, 2),
    HEARD_MUSIC("Heard someone play the {what}", "Good music lifts the heart.", 3f, Emotion.JOY, 5f, 2),
    CROPS_LOST("Lost the {what} to the weather", "A season's work, gone.", -4f, Emotion.SADNESS, 8f, 2),
    ADMIRED_DECOR("Admired the {what}", "The {what} makes the room feel finer.", 3f, Emotion.JOY, 6f, 2),
    HAD_DRINK("Enjoyed a drink", "A drink takes the edge off.", 6f, Emotion.JOY, 8f, 1),
    HAD_SMOKE("Enjoyed a smoke", "Nothing beats a good smoke.", 5f, Emotion.JOY, 6f, 1),
    HANGOVER("Woke with a sore head", "My head is pounding.", -6f, Emotion.STRESS, 8f, 1),
    CRAVING("Craving {what}", "I could really use {what}.", -5f, Emotion.STRESS, 6f, 1),
    BIRTHDAY("Had a birthday", "Another year older. I'm {what} now.", 3f, Emotion.JOY, 12f, 1),
    SHAGGY("Hair has grown out of hand", "My hair is a mess. I need a trim.", -2f, Emotion.STRESS, 8f, 1),
    FRESH_CUT("Got a fresh trim", "Fresh trim. I feel like myself again.", 4f, Emotion.JOY, 10f, 1, 2f, true),
    FRESH_SHAVE("Got a clean shave", "Clean shaven. That feels good.", 3f, Emotion.JOY, 10f, 1, 2f, true),
    PARCHED("Went dry with thirst", "I'm so thirsty.", -5f, Emotion.STRESS, 5f, 1),
    SWEATED("Sweltered in the heat", "I'm drenched in sweat.", -4f, Emotion.STRESS, 5f, 1),
    CHILLED("Chilled to the bone", "I can't get the chill out of my bones.", -3f, Emotion.SADNESS, 8f, 1),
    FELL_ILL("Fell ill with {what}", "I feel awful. It's the {what}.", -8f, Emotion.SADNESS, 24f, 1),
    RECOVERED("Recovered from {what}", "I'm finally over the {what}.", 6f, Emotion.JOY, 20f, 1),
    EXPECTING("Found out a baby is coming", "A baby. We're going to have a baby.", 14f, Emotion.JOY, 160f, 1),
    BEAST_ATTACK("Was attacked by a {what}", "That {what} nearly killed me.", -10f, Emotion.FEAR, 48f, 2),
    SAW_BEAST_ATTACK("Saw a {what} attack", "I saw that {what} go for them.", -4f, Emotion.FEAR, 24f, 2),
    KILLED_BEAST("Killed a {what}", "I killed a {what}. I'll be telling that story for years.", 12f, Emotion.JOY, 72f, 2),
    HUNT_SUCCESS("Brought down a {what}", "A clean kill. The camp will eat.", 4f, Emotion.JOY, 10f, 2),
    BUTCHERED("Butchered a carcass", "I can still smell the blood.", -3f, Emotion.STRESS, 6f, 1),
    FORCED_WORK("Was ordered to do {what}", "I'm being made to do this. Nobody asked me.", -6f, Emotion.ANGER, 14f, 2),
    GOOD_SHAPE("Felt strong and fit", "I feel strong today.", 4f, Emotion.JOY, 10f, 1),
    HAD_BABY("Welcomed {what}", "{what} is here. I can hardly believe it.", 25f, Emotion.JOY, 240f, 2),
    LOST_BABY("Lost a baby", "I keep thinking of the baby we lost.", -30f, Emotion.SADNESS, 400f, 2),
    BABY_WELL("Looked after the little ones", "It's good to see the children well.", 3f, Emotion.JOY, 8f, 1),
    GREW_UP("Saw {who} grow up", "{who} is all grown up. Where did the years go?", 8f, Emotion.JOY, 60f, 2, 4f, true),
    SLEPT_BESIDE("Slept beside {who}", "I love waking up next to {who}.", 4f, Emotion.JOY, 16f, 1, 2f, true),

    HURT("Got hurt: {what}", "It hurts. I {what}.", -8f, Emotion.FEAR, 24f, 3),
    LOST_LIMB("Lost {what}", "I'll never get {what} back.", -25f, Emotion.SADNESS, 240f, 3),
    SAW_FIGHT("Saw a fight", "People came to blows today.", -3f, Emotion.FEAR, 8f, 1),
    FOUGHT("Got in a fight with {who}", "I can't believe it came to blows with {who}.", -6f, Emotion.ANGER, 24f, 2, -10f, true),
    BEATEN_BY("{who} beat me up", "{who} beat me up. I won't forget it.", -12f, Emotion.ANGER, 48f, 2, -20f, true),
    WON_FIGHT("Beat {who} in a fight", "{who} had it coming.", 2f, Emotion.ANGER, 24f, 1, -10f, true),
    TENDED_BY("{who} tended my wounds", "{who} patched me up.", 5f, Emotion.JOY, 24f, 2, 10f, true),
    SAVED_BY("{who} saved my life", "I owe {who} my life.", 12f, Emotion.JOY, 240f, 1, 35f, true),
    BOTCHED_BY("{who} botched my treatment", "{who} made it worse.", -10f, Emotion.ANGER, 72f, 1, -20f, true),
    SURGERY_AWAKE("Had surgery while awake", "I felt every cut of that surgery.", -10f, Emotion.FEAR, 48f, 1),
    SAVED_LIFE("Saved {who}'s life", "I saved {who}'s life today.", 10f, Emotion.JOY, 72f, 2, 10f, true),
    LOST_PATIENT("Lost {who} under my hands", "I couldn't save {who}.", -14f, Emotion.SADNESS, 120f, 1, 0f, true),
    DEATH_FRIEND("{who} died", "I miss {who}.", -14f, Emotion.SADNESS, 168f, 3, 0f, true),
    DEATH_PARTNER("Lost {who}, my partner", "How do I go on without {who}?", -35f, Emotion.SADNESS, 480f, 1, 0f, true),
    DEATH_SOMEONE("{who} died", "Poor {who}.", -4f, Emotion.SADNESS, 48f, 3, 0f, true),

    JOINED_CIRCLE("Became part of {what}", "{what} feels like family.", 9f, Emotion.JOY, 72f, 1),
    LEFT_CIRCLE("Drifted away from {what}", "I don't fit with {what} any more.", -5f, Emotion.SADNESS, 48f, 1),
    BETRAYED("{who} betrayed me: {what}", "I trusted {who}. How could they?", -22f, Emotion.ANGER, 240f, 2, -45f, true),
    BETRAYED_FRIEND("Betrayed {who}", "I did {who} wrong.", -4f, Emotion.SADNESS, 72f, 2, -10f, true),
    HEARD_BETRAYAL("Heard {who} betrayed {what}", "{who} cannot be trusted.", -3f, Emotion.ANGER, 72f, 2, -12f, true),
    CALMED_BY("{who} calmed me down", "{who} talked me down. I'm grateful.", 5f, Emotion.JOY, 24f, 2, 8f, true),
    CALMED_SOMEONE("Calmed {who} down", "I think I helped {who}.", 3f, Emotion.JOY, 12f, 2, 2f, true),
    CHEERED_BY("{who} cheered me up", "{who} always knows how to lift me.", 8f, Emotion.JOY, 24f, 2, 8f, true),
    CHEERED_SOMEONE("Cheered {who} up", "It feels good to make {who} smile.", 4f, Emotion.JOY, 12f, 2, 2f, true),
    BRUSHED_OFF("{who} brushed off my kindness", "{who} didn't want my help.", -3f, Emotion.SADNESS, 10f, 1, -2f, true),
    VENTED("Let the anger out", "I said what I felt. It helped, a little.", 2f, Emotion.JOY, 6f, 1),
    HYSTERIA("Fell apart completely", "I couldn't stop shaking. I lost myself.", -20f, Emotion.FEAR, 96f, 1),
    SAW_HYSTERIA("Saw {who} fall apart", "{who} wasn't themselves. It scared me.", -5f, Emotion.FEAR, 24f, 1, 0f, true),
    RECOVERED_HYSTERIA("Came back to myself", "I'm myself again. Barely.", 6f, Emotion.JOY, 48f, 1),
    THERAPY("Talked things through with {who}", "Talking with {who} helps.", 10f, Emotion.JOY, 48f, 3, 8f, true),
    HELPED_THROUGH("Helped {who} through a hard time", "I think I got through to {who}.", 4f, Emotion.JOY, 24f, 3, 2f, true),
    ARRESTED("Was held by {who}", "{who} locked me down. It's humiliating.", -10f, Emotion.ANGER, 48f, 1, -10f, true),
    SAW_ORDER("Saw the law keep the peace", "Someone is keeping order.", 3f, Emotion.JOY, 24f, 1),
    WITHDRAWING("Withdrawing from {what}", "I need {what} so badly. I can't stop shaking.", -14f, Emotion.STRESS, 5f, 1),
    DOSED("Took laudanum", "The pain slipped away. Everything is soft.", 9f, Emotion.JOY, 5f, 1),
    STEPPED_IN("Stepped in {what}", "Ugh. {what} on the floor, and now on my feet.", -4f, Emotion.STRESS, 2f, 1),
    SLIPPED("Slipped over", "I went down hard on the wet floor, and people saw.", -7f, Emotion.STRESS, 4f, 1),
    MESSY_PLACE("Lives in a mess", "This filth is getting to me. Nothing is clean.", -8f, Emotion.STRESS, 5f, 1),
    CLEAN_PLACE("A clean home", "It is good to see the place spotless.", 4f, Emotion.JOY, 5f, 1),
    SAW_FIRE("Saw a fire", "Flames on the floor! That was close.", -9f, Emotion.FEAR, 6f, 1),
    STIMMED("Felt a rush", "I feel sharp and tireless. I could do anything.", 8f, Emotion.JOY, 4f, 1),
    CALMED("Felt at ease", "The tension is gone. Everything is slow and kind.", 7f, Emotion.JOY, 4f, 1),
    NEAR_DEATH("Nearly died of it", "I nearly died. I woke up not knowing where I was.", -14f, Emotion.FEAR, 72f, 1),
    COMMITTED_MURDER("Killed {who}", "I killed {who}. I can't undo it.", -26f, Emotion.SADNESS, 360f, 1),
    SAW_MURDER("Saw {who} kill someone", "{who} killed someone in front of me.", -14f, Emotion.FEAR, 120f, 1, -30f, true),
    FRIEND_MURDERED("{who} killed my friend {what}", "{who} killed {what}. I will never forgive that.", -24f, Emotion.ANGER, 360f, 1, -60f, true),
    PROUD_ROLE("Was made {what}", "They trust me as {what}.", 14f, Emotion.JOY, 120f, 1),
    LOST_ROLE("Lost the post of {what}", "I'm no longer {what}.", -8f, Emotion.SADNESS, 72f, 1),
    GOOD_LEADER("Content under {what}", "{what} looks after us.", 3f, Emotion.JOY, 24f, 1),
    BAD_LEADER("Resents {what}", "{what} is no good for us.", -4f, Emotion.ANGER, 24f, 1),
    SAW_BODY("Saw a dead body", "A body lying there, and no one has seen to it.", -7f, Emotion.SADNESS, 10f, 1),
    SLEPT_DORM("Slept in the dorm", "No privacy at all in here.", -3f, Emotion.STRESS, 12f, 1),
    TREATED_BADLY("Left to suffer", "I'm hurt, and nobody has a bed for me.", -6f, Emotion.STRESS, 8f, 1),
    NURSED("Nursed back to health", "They looked after me. I'm on the mend.", 5f, Emotion.JOY, 24f, 1),
    SAW_BRAWL("Saw a bloody brawl", "That fight was brutal. Blood everywhere.", -6f, Emotion.FEAR, 12f, 1),
    LOST_PART("Lost {what}", "I'm missing {what}, for good.", -16f, Emotion.SADNESS, 200f, 1),
    EXILED_FRIEND("{who} was cast out", "{who} was driven out. I miss {who}.", -16f, Emotion.SADNESS, 200f, 2, 0f, true),
    EXILED_PARTNER("{who}, my partner, was cast out", "They sent {who} away. I'll never forgive this.", -34f, Emotion.ANGER, 480f, 1, 0f, true),
    SAW_EXILE("Saw {who} driven out", "They threw {who} out. It could be me next.", -4f, Emotion.FEAR, 36f, 1, 0f, true),
    ON_THRONE("Rules from a throne", "I sit on a throne. This is how a ruler should live.", 8f, Emotion.JOY, 30f, 1),
    NO_THRONE("Has no throne", "A ruler with no throne. It is a little shameful.", -3f, Emotion.STRESS, 30f, 1),
    INTIMATE("Spent the night with {who}", "Being close to {who} is the best part of the day.", 5f, Emotion.JOY, 20f, 1, 2f, true),
    BORN_DEFECT("Child born with {what}", "My child was born with {what}. I only want them to be all right.", -12f, Emotion.SADNESS, 160f, 1),
    CRIB_BABY("Laid the baby in a crib", "The little one sleeps safe in a proper crib.", 3f, Emotion.JOY, 24f, 1),
    ENGAGED("Got engaged to {who}", "I'm going to marry {who}!", 14f, Emotion.JOY, 120f, 1, 8f, true),
    WEDDING("Married {who}", "I'm married to {who}. What a day that was.", 28f, Emotion.JOY, 480f, 1, 12f, true),
    WEDDING_GUEST("Went to a wedding", "It was a lovely wedding.", 6f, Emotion.JOY, 24f, 1),
    PROPOSAL_REFUSED("{who} said no", "I asked {who} to marry me, and {who} said no.", -14f, Emotion.SADNESS, 120f, 1, -6f, true),
    BECAME_GODPARENT("Chosen as godparent to {what}", "I'm {what}'s godparent. I will look out for them.", 8f, Emotion.JOY, 160f, 1),
    ADOPTED_CHILD("Took in {what}", "{what} is mine to look after now.", 12f, Emotion.JOY, 240f, 2),
    WAS_ADOPTED("Taken in by {who}", "{who} took me in. I am not alone.", 10f, Emotion.JOY, 200f, 1, 15f, true),
    CHOKED("Choked on smoke", "I could not breathe in there.", -12f, Emotion.FEAR, 30f, 1),
    FIRE_FRIGHT("Ran from a fire", "That fire was too close.", -5f, Emotion.FEAR, 8f, 1),
    SMELLED_GAS("Smelled firedamp", "That sour gas smell means danger.", -5f, Emotion.FEAR, 10f, 1),
    SMELLED_DEATH("Smelled death", "I could smell something dead.", -7f, Emotion.SADNESS, 14f, 1),
    SMELLED_ROT("Smelled rot", "Something around here is rotting.", -3f, Emotion.STRESS, 6f, 1),
    SMELLED_FOOD("Smelled a good meal", "Something smelled wonderful.", 4f, Emotion.JOY, 4f, 1),
    SMELLED_BAD_FOOD("Smelled burnt food", "Someone burnt the food.", -2f, Emotion.STRESS, 4f, 1),
    SAW_GHOST("Saw a ghost", "I saw {what}'s ghost. It was real.", -9f, Emotion.FEAR, 24f, 1),
    BURIED_DEAD("Buried the dead", "We laid them to rest properly.", 3f, Emotion.SADNESS, 12f, 1),
    CARAVAN_HOME("Came home from the road", "Home at last, and the trip was worth it.", 7f, Emotion.JOY, 16f, 1),
    CARAVAN_HARD("A hard road", "The road took too much from us.", -9f, Emotion.STRESS, 16f, 1);

    fun fill(s: String, who: String, what: String): String = s.replace("{who}", who).replace("{what}", what)
}

class Memory(
    val kind: MemoryKind,
    val tick: Long,
    val strength: Float,
    val about: Int = -1,
    val what: String = ""
) : Serializable {
    fun current(now: Long): Float {
        val hours = (now - tick).toFloat() / TICKS_PER_HOUR
        return strength * 0.5f.pow(hours / kind.halfLifeHours)
    }

    companion object { private const val serialVersionUID = 1L }
}

class SkillState(var level: Int, var xp: Float, val talent: Float, val passion: Passion) : Serializable {
    fun xpToNext(): Float = 60f * (level + 1).toFloat().pow(1.6f)
    fun progress(): Float = clamp(xp / xpToNext(), 0f, 1f)

    companion object { private const val serialVersionUID = 1L }
}

class Relation(
    val other: Int,
    var opinion: Float,
    var familiarity: Float,
    val chemistry: Float,
    val compat: Float
) : Serializable {
    var partner = false
    var kin = ""            // "sister", "husband"… from their shared history
    var friendFlag = false
    var rivalFlag = false
    var flirts = 0
    var engaged = false     // promised to marry; the wedding is planned
    var married = false
    var partnerSince = 0L   // when they became a couple (0 for couples from before)
    var lastProposal = -1000000L

    fun label(): String = if (kin.isNotEmpty()) kin.replaceFirstChar { it.uppercase() } + baseLabel().let { if (it == "Acquaintance" || it == "Stranger" || it == "Partner") "" else " · $it" } else baseLabel()

    fun baseLabel(): String = when {
        partner -> "Partner"
        opinion >= 60 && familiarity >= 0.4f -> "Close friend"
        opinion >= 25 && familiarity >= 0.2f -> "Friend"
        opinion <= -50 -> "Enemy"
        opinion <= -20 -> "Rival"
        chemistry > 0.6f && opinion > 30 && familiarity > 0.25f -> "Crush"
        familiarity < 0.1f -> "Stranger"
        else -> "Acquaintance"
    }

    val isFriend: Boolean get() = opinion >= 25 && familiarity >= 0.2f
    val isRival: Boolean get() = opinion <= -20

    companion object { private const val serialVersionUID = 1L }
}

enum class AmbitionKind(val label: String) {
    MASTER_SKILL("Master a craft"),
    MAKE_FRIENDS("Make close friends"),
    FIND_LOVE("Find love"),
    BE_LIKED("Be well liked"),
    EXPLORE("Explore the land"),
    PROVIDE("Provide for the camp"),
    OWN_ROOM("A room of one's own")
}

class Ambition(val kind: AmbitionKind, val skill: Skill?, val target: Int) : Serializable {
    var progress = 0f
    var done = false

    fun describe(): String = when (kind) {
        AmbitionKind.MASTER_SKILL -> "Reach level $target in ${skill?.label}"
        AmbitionKind.MAKE_FRIENDS -> "Have $target friends"
        AmbitionKind.FIND_LOVE -> "Find a partner"
        AmbitionKind.BE_LIKED -> "Be liked by everyone (average opinion $target+)"
        AmbitionKind.EXPLORE -> "See $target% of the land"
        AmbitionKind.PROVIDE -> "Bring $target berries to camp"
        AmbitionKind.OWN_ROOM -> "Have a bedroom of my own"
    }

    companion object { private const val serialVersionUID = 1L }
}

fun describeTrait(v: Float, low: String, high: String): String = when {
    v > 0.6f -> "Very $high"
    v > 0.2f -> high.replaceFirstChar { it.uppercase() }
    v < -0.6f -> "Very $low"
    v < -0.2f -> low.replaceFirstChar { it.uppercase() }
    else -> "Balanced"
}

fun signed(v: Float): String {
    val r = Math.round(v)
    return if (r > 0) "+$r" else "$r"
}

@Suppress("unused")
fun absMax(a: Float, b: Float): Float = if (abs(a) > abs(b)) a else b
