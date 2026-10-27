package com.m0e_n00b.viriviri

/** One actor-scoped owner for every appearance of a comment. No component owns a like boolean. */
internal data class CommentVote(val count: Long?, val liked: Boolean?, val pending: Boolean = false,
    val uncertain: Boolean = false, val message: String? = null, val reading: Boolean = false)

internal class CommentVotes {
  private data class Actor(val uid: Long?, val revision: Long, val aid: Long)
  private data class Target(val uid: Long?, val aid: Long, val rpid: Long)
  private data class Observed(val vote: CommentVote, val stamp: Long)
  private data class Receipt(val revision: Long, val before: CommentVote, val after: CommentVote,
      val desired: Boolean, val stamp: Long, val at: Long = System.nanoTime())
  private var actor: Actor? = null
  private var clock = 0L
  private val observed = mutableMapOf<Long, Observed>()
  private val receipts = linkedMapOf<Target, Receipt>()
  private fun actor(id: EngagementIdentity) = Actor(id.uid, id.revision, id.aid)
  private fun target(id: EngagementIdentity, rpid: Long) = Target(id.uid, id.aid, rpid)
  fun stamp() = ++clock
  fun bind(id: EngagementIdentity?) { actor = id?.let(::actor); observed.clear() }
  fun value(id: EngagementIdentity, row: VideoComment): CommentVote {
    val raw = if (actor == actor(id)) observed[row.id]?.vote else null
    val base = raw ?: CommentVote(row.likeCount, row.liked)
    val receipt = receipts[target(id, row.id)] ?: return base
    // A session change must not reuse an earlier session's actor-like boolean.
    return if (receipt.revision == id.revision) receipt.after
      else if (!receipt.after.pending && !receipt.after.uncertain) base
      else base.copy(pending = receipt.after.pending, uncertain = receipt.after.uncertain,
          message = receipt.after.message, reading = receipt.after.reading)
  }
  fun observe(id: EngagementIdentity, rows: List<VideoComment>, stamp: Long): Set<Long> {
    if (actor != actor(id)) return emptySet()
    val resolved = mutableSetOf<Long>()
    for (row in rows.flatMap { listOf(it) + it.previews }) {
      val previous = observed[row.id]
      if (previous != null && previous.stamp > stamp) continue
      val raw = CommentVote(row.likeCount, row.liked)
      val key = target(id, row.id)
      val receipt = receipts[key]
      if (receipt != null && stamp > receipt.stamp && !receipt.after.pending) {
        if (receipt.after.uncertain) {
          // Omission, null action or the opposite state never proves an unknown POST failed.
          if (raw.liked == receipt.desired) { receipts.remove(key); resolved += row.id }
        } else if (receipt.revision != id.revision ||
            (raw.liked == receipt.desired && (receipt.after.count == null || raw.count == receipt.after.count)) ||
            System.nanoTime() - receipt.at >= 30_000_000_000L) receipts.remove(key)
      }
      observed[row.id] = Observed(raw, stamp)
    }
    return resolved
  }
  fun snapshot(id: EngagementIdentity, rows: List<VideoComment>): Map<Long, CommentVote> {
    val all = rows.flatMap { listOf(it) + it.previews }.distinctBy { it.id }
    observed.keys.retainAll(all.map { it.id }.toSet())
    return all.associate { it.id to value(id, it) }
  }
  fun begin(id: EngagementIdentity, row: VideoComment): Boolean {
    val before = value(id, row)
    if (before.liked == null || before.pending || before.uncertain ||
        (before.liked == false && before.count == Long.MAX_VALUE)) return false
    val desired = !before.liked
    val count = before.count?.let { if (desired) it + 1 else (it - 1).coerceAtLeast(0) }
    receipts[target(id, row.id)] = Receipt(id.revision, before.copy(message = null),
        CommentVote(count, desired, pending = true), desired, stamp())
    trim()
    return true
  }
  fun desired(id: EngagementIdentity, row: VideoComment) = receipts.getValue(target(id, row.id)).desired
  fun finish(id: EngagementIdentity, row: VideoComment, unknown: Boolean = false, error: String? = null) {
    val key = target(id, row.id)
    val receipt = receipts[key] ?: return
    val after = when {
      unknown -> receipt.before.copy(uncertain = true, message = "点赞结果未确认，不会重复提交")
      error != null -> receipt.before.copy(message = error)
      else -> receipt.after.copy(pending = false, message = null)
    }
    val terminal = stamp()
    receipts[key] = receipt.copy(after = after, desired = if (error != null) receipt.before.liked!! else receipt.desired,
        stamp = terminal, at = System.nanoTime())
    if (actor == actor(id) && !unknown) {
      // Evicting a receipt must not reveal an older retained parent-row snapshot.
      observed[row.id] = Observed(after.copy(message = null), terminal)
    }
    trim()
  }
  fun reading(id: EngagementIdentity, row: VideoComment, reading: Boolean, error: String? = null) {
    val key = target(id, row.id)
    val receipt = receipts[key]?.takeIf { it.after.uncertain } ?: return
    receipts[key] = receipt.copy(after = receipt.after.copy(reading = reading,
        message = error ?: receipt.after.message ?: "点赞结果未确认，不会重复提交"))
  }
  private fun trim() {
    while (receipts.size > 128) {
      val oldest = receipts.entries.firstOrNull { !it.value.after.pending && !it.value.after.uncertain } ?: break
      receipts.remove(oldest.key)
    }
  }
}
