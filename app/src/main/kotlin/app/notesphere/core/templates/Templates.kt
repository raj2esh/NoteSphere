package app.notesphere.core.templates

import app.notesphere.core.graph.MindMap
import app.notesphere.core.model.*

data class Template(val id: String, val name: String, val description: String, val category: String, val kind: WorkspaceKind = WorkspaceKind.CANVAS, val build: (now: Long) -> WorkspaceDoc)

/** Tiny builder so each template reads like the board it creates. Everything produced is ordinary, editable workspace content. */
private class TB(val name: String, val desc: String, val now: Long, val kind: WorkspaceKind = WorkspaceKind.CANVAS, val templateId: String) {
    val wsId = newId(); val notes = ArrayList<Note>(); val conns = ArrayList<Connection>(); private val keys = HashMap<String, String>()
    fun n(key: String, type: NoteType, title: String, x: Float, y: Float, content: String = "", color: Int = 0, w: Float? = null, h: Float? = null, tags: List<String> = emptyList(), items: List<String> = emptyList(), done: Boolean = false): String {
        val (dw, dh) = app.notesphere.core.doc.DocOps.defaultSize(type)
        val id = newId(); keys[key] = id
        notes += Note(id, wsId, type, title, content, x, y, w ?: dw, h ?: dh, color, tags, createdAt = now, updatedAt = now, done = done,
            checklist = items.map { CheckItem(newId(), it) }, language = if (type == NoteType.CODE) "text" else null)
        return id
    }
    fun l(a: String, b: String, type: RelationType = RelationType.RELATED_TO, label: String = "") {
        conns += Connection(newId(), wsId, keys.getValue(a), keys.getValue(b), type, label, directed = type.directedByDefault)
    }
    fun doc(root: String? = null) = WorkspaceDoc(workspace = Workspace(wsId, name, desc, now, now, now, kind = kind, rootNoteId = root?.let { keys[it] }, templateId = templateId), notes = notes, connections = conns)
}

object Templates {
    val all: List<Template> = listOf(
        Template("project-planning", "Project planning", "Goals, milestones, tasks and risks on one board.", "Work") { now ->
            val t = TB("Project plan", "Goals, milestones, tasks and risks", now, templateId = "project-planning")
            t.n("goal", NoteType.HEADING, "Project goal", 0f, 0f, color = 1)
            t.n("scope", NoteType.TEXT, "Scope", -280f, 140f, "What is in and out of scope? Write it down so it can be checked later.", 2)
            t.n("m1", NoteType.TASK, "Milestone 1 · Kickoff", 0f, 150f, color = 3); t.n("m2", NoteType.TASK, "Milestone 2 · Beta", 260f, 150f, color = 3); t.n("m3", NoteType.TASK, "Milestone 3 · Launch", 520f, 150f, color = 3)
            t.n("tasks", NoteType.CHECKLIST, "This week", 0f, 300f, items = listOf("Define owners", "Break down milestone 1", "Schedule review"), color = 0, h = 170f)
            t.n("risk", NoteType.TEXT, "Risks", 280f, 320f, "What could derail us? Add mitigation next to each risk.", 4)
            t.l("goal", "m1", RelationType.PARENT_OF); t.l("m1", "m2", RelationType.DEPENDS_ON, "then"); t.l("m2", "m3", RelationType.DEPENDS_ON, "then"); t.l("goal", "scope", RelationType.RELATED_TO); t.l("m1", "tasks", RelationType.RELATED_TO); t.l("m3", "risk", RelationType.RELATED_TO)
            t.doc()
        },
        Template("paper-reading", "Research paper reading", "Question, claims, methods, evidence and your critique.", "Research") { now ->
            val t = TB("Paper notes", "Reading one paper critically", now, templateId = "paper-reading")
            t.n("ref", NoteType.LINK, "Paper reference", 0f, 0f, "Add the DOI or link as the attachment", 1)
            t.n("q", NoteType.HEADING, "Research question", 300f, -10f, color = 1); t.n("claim", NoteType.QUOTE, "Key claim", 300f, 100f, "Paste the sentence that states the main result.", 5)
            t.n("method", NoteType.TEXT, "Method", 0f, 150f, "Data, model, experimental setup.", 2); t.n("evidence", NoteType.TEXT, "Evidence", 300f, 270f, "Figures and numbers that support the claim.", 3)
            t.n("crit", NoteType.TEXT, "My critique", 0f, 320f, "Weak points, missing controls, what I would test next.", 4); t.n("todo", NoteType.CHECKLIST, "Follow-ups", 580f, 150f, items = listOf("Read cited work", "Re-run analysis", "Summarise for the group"), h = 160f)
            t.l("ref", "q", RelationType.REFERENCE_TO); t.l("q", "claim", RelationType.PARENT_OF); t.l("method", "evidence", RelationType.SUPPORTS); t.l("evidence", "claim", RelationType.SUPPORTS); t.l("crit", "claim", RelationType.CONTRADICTS, "doubts"); t.l("claim", "todo", RelationType.RELATED_TO)
            t.doc()
        },
        Template("literature-review", "Literature review", "Themes with the sources that support or contradict them.", "Research") { now ->
            val t = TB("Literature review", "Themes and sources", now, templateId = "literature-review")
            t.n("topic", NoteType.HEADING, "Review topic", 260f, 0f, color = 1)
            t.n("th1", NoteType.TEXT, "Theme A", 0f, 150f, "Summarise what the literature says.", 2); t.n("th2", NoteType.TEXT, "Theme B", 260f, 150f, "Summarise what the literature says.", 3); t.n("th3", NoteType.TEXT, "Theme C", 520f, 150f, "Summarise what the literature says.", 5)
            t.n("s1", NoteType.LINK, "Source 1", -20f, 300f, color = 2); t.n("s2", NoteType.LINK, "Source 2", 220f, 330f, color = 3); t.n("s3", NoteType.LINK, "Source 3", 480f, 300f, color = 5)
            t.n("gap", NoteType.TEXT, "Research gap", 260f, -150f, "What is nobody answering yet?", 4)
            t.l("topic", "th1", RelationType.PARENT_OF); t.l("topic", "th2", RelationType.PARENT_OF); t.l("topic", "th3", RelationType.PARENT_OF)
            t.l("s1", "th1", RelationType.SUPPORTS); t.l("s2", "th2", RelationType.SUPPORTS); t.l("s3", "th3", RelationType.SUPPORTS); t.l("s3", "th1", RelationType.CONTRADICTS, "disagrees"); t.l("gap", "topic", RelationType.RELATED_TO)
            t.doc()
        },
        Template("study-notes", "Study notes", "Concepts, definitions, examples and a review checklist.", "Learning") { now ->
            val t = TB("Study notes", "Concept map for a subject", now, templateId = "study-notes")
            t.n("subj", NoteType.HEADING, "Subject", 0f, 0f, color = 1)
            t.n("c1", NoteType.TEXT, "Concept 1", -240f, 140f, "Definition in your own words.", 2); t.n("c2", NoteType.TEXT, "Concept 2", 40f, 160f, "Definition in your own words.", 3)
            t.n("ex", NoteType.CODE, "Worked example", 320f, 150f, "Step 1\nStep 2\nStep 3", 0); t.n("rev", NoteType.CHECKLIST, "Review before the exam", -240f, 320f, items = listOf("Re-read definitions", "Redo examples", "Explain it aloud"), h = 160f)
            t.n("q", NoteType.QUOTE, "Remember", 60f, 330f, "The one idea that ties everything together.", 5)
            t.l("subj", "c1", RelationType.PARENT_OF); t.l("subj", "c2", RelationType.PARENT_OF); t.l("c2", "ex", RelationType.REFERENCE_TO); t.l("c1", "c2", RelationType.RELATED_TO); t.l("q", "c2", RelationType.SUPPORTS)
            t.doc()
        },
        Template("lecture-notes", "Lecture notes", "Capture a lecture: topics, key points, questions and action items.", "Learning") { now ->
            val t = TB("Lecture notes", "Capture and follow up", now, templateId = "lecture-notes")
            t.n("title", NoteType.HEADING, "Lecture title · date", 0f, 0f, color = 1)
            t.n("k1", NoteType.TEXT, "Key point 1", -20f, 120f, "", 2); t.n("k2", NoteType.TEXT, "Key point 2", 200f, 120f, "", 2); t.n("k3", NoteType.TEXT, "Key point 3", 420f, 120f, "", 2)
            t.n("qs", NoteType.CHECKLIST, "Questions to ask", 0f, 270f, items = listOf("Unclear: …", "Check reading: …"), h = 150f); t.n("act", NoteType.TASK, "Assignment due", 260f, 290f, color = 4)
            t.l("title", "k1", RelationType.PARENT_OF); t.l("title", "k2", RelationType.PARENT_OF); t.l("title", "k3", RelationType.PARENT_OF); t.l("k2", "qs", RelationType.RELATED_TO)
            t.doc()
        },
        Template("brainstorm", "Brainstorming", "A mind map to dump ideas around one question.", "Creative", WorkspaceKind.MINDMAP) { now ->
            var d = MindMap.create("Brainstorm", "What is the question?", now)
            val root = d.workspace.rootNoteId!!
            var ids = ArrayList<String>()
            for (title in listOf("Ideas", "Constraints", "Audience", "Wild cards")) { val (nd, id) = MindMap.addChild(d, root, now, title)!!; d = nd; ids += id }
            for ((p, c) in listOf(0 to "Idea one", 0 to "Idea two", 1 to "Budget", 1 to "Time", 2 to "Who needs this?", 3 to "What if it were free?")) { d = MindMap.addChild(d, ids[p], now, c)!!.first }
            d = MindMap.recolorBranches(MindMap.autoLayout(d, now), now); d
        },
        Template("weekly-planning", "Weekly planning", "Seven day columns plus priorities and a review.", "Productivity") { now ->
            val t = TB("Week plan", "Plan, do, review", now, templateId = "weekly-planning")
            t.n("pri", NoteType.HEADING, "Top 3 priorities", 0f, -140f, color = 1, w = 520f)
            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEachIndexed { i, d -> t.n("d$i", NoteType.CHECKLIST, d, i * 225f - 40f, 0f, items = listOf("…"), color = if (i >= 5) 6 else 0, h = 140f) }
            t.n("rev", NoteType.TEXT, "Friday review", 0f, 190f, "What went well? What will I change next week?", 3, w = 520f)
            t.l("pri", "d0", RelationType.RELATED_TO); t.l("d4", "rev", RelationType.REFERENCE_TO)
            t.doc()
        },
        Template("problem-solving", "Problem solving", "Define, diagnose, ideate, decide, act.", "Productivity") { now ->
            val t = TB("Problem solving", "From problem to decision", now, templateId = "problem-solving")
            t.n("p", NoteType.HEADING, "The problem", 0f, 0f, color = 4); t.n("w", NoteType.TEXT, "Why does it happen? (5 whys)", 280f, -40f, "1. …\n2. …\n3. …", 5)
            t.n("o1", NoteType.TEXT, "Option A", 280f, 140f, "Pros / cons", 2); t.n("o2", NoteType.TEXT, "Option B", 280f, 280f, "Pros / cons", 2)
            t.n("dec", NoteType.QUOTE, "Decision", 560f, 190f, "We will … because …", 3); t.n("act", NoteType.CHECKLIST, "Next actions", 560f, 350f, items = listOf("Owner + date", "Tell stakeholders"), h = 140f)
            t.l("p", "w", RelationType.RELATED_TO); t.l("w", "o1", RelationType.PARENT_OF); t.l("w", "o2", RelationType.PARENT_OF); t.l("o1", "dec", RelationType.SUPPORTS); t.l("o2", "dec", RelationType.CONTRADICTS, "rejected"); t.l("dec", "act", RelationType.PARENT_OF)
            t.doc()
        },
        Template("software-architecture", "Software architecture", "Clients, services, data stores and decisions.", "Work") { now ->
            val t = TB("Architecture", "System overview and decisions", now, templateId = "software-architecture")
            t.n("app", NoteType.HEADING, "Mobile app", 0f, 0f, color = 1); t.n("api", NoteType.TEXT, "API gateway", 300f, 0f, "Auth, rate limits, routing.", 2)
            t.n("svc1", NoteType.TEXT, "Notes service", 600f, -100f, "CRUD for notes", 2); t.n("svc2", NoteType.TEXT, "Search service", 600f, 100f, "Full-text index", 2)
            t.n("db", NoteType.CODE, "Storage", 900f, 0f, "PostgreSQL: notes, links\nBlob store: attachments", 0)
            t.n("adr", NoteType.QUOTE, "Decision record", 300f, 200f, "Chose a monolith first: fewer moving parts until the domain is clear.", 5)
            t.l("app", "api", RelationType.DEPENDS_ON, "HTTPS"); t.l("api", "svc1", RelationType.DEPENDS_ON); t.l("api", "svc2", RelationType.DEPENDS_ON); t.l("svc1", "db", RelationType.DEPENDS_ON); t.l("svc2", "db", RelationType.DEPENDS_ON); t.l("adr", "api", RelationType.REFERENCE_TO)
            t.doc()
        },
        Template("personal-knowledge-map", "Personal knowledge map", "Areas of interest, projects and the notes that connect them.", "Creative") { now ->
            val t = TB("My knowledge map", "Areas, projects, sources", now, templateId = "personal-knowledge-map")
            t.n("me", NoteType.HEADING, "Me", 0f, 0f, color = 1, w = 180f)
            t.n("a1", NoteType.TEXT, "Area · Health", -300f, -140f, "", 3); t.n("a2", NoteType.TEXT, "Area · Craft", 300f, -140f, "", 5); t.n("a3", NoteType.TEXT, "Area · Learning", 0f, 190f, "", 2)
            t.n("p1", NoteType.TASK, "Project: run 10k", -300f, 20f, color = 3); t.n("p2", NoteType.TASK, "Project: ship side project", 300f, 20f, color = 5)
            t.n("s", NoteType.LINK, "Favourite source", 300f, 190f, color = 2)
            t.l("me", "a1", RelationType.PARENT_OF); t.l("me", "a2", RelationType.PARENT_OF); t.l("me", "a3", RelationType.PARENT_OF); t.l("a1", "p1", RelationType.PARENT_OF); t.l("a2", "p2", RelationType.PARENT_OF); t.l("a3", "s", RelationType.REFERENCE_TO); t.l("s", "p2", RelationType.SUPPORTS)
            t.doc("me")
        },
    )
    fun byId(id: String) = all.firstOrNull { it.id == id }
}
