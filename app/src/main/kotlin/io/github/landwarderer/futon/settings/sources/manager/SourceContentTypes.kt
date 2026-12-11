package io.github.landwarderer.futon.settings.sources.manager

import io.github.landwarderer.futon.core.model.unwrap
import io.github.landwarderer.futon.mihon.model.MihonMangaSource
import io.github.landwarderer.futon.novel.data.source.NovelParserSource
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.MangaParserSource
import org.koitharu.kotatsu.parsers.model.MangaSource
import io.github.landwarderer.futon.mihon.parsers.model.ContentType as MihonContentType

/** The content type of a source in the terms of the built-in parsers, so one filter covers every kind of source. */
internal fun MangaSource.toKotatsuContentType(): ContentType? = when (val source = unwrap()) {
	is MangaParserSource -> source.contentType
	is NovelParserSource -> source.contentType
	is MihonMangaSource -> source.contentType.toKotatsuContentType()
	else -> null
}

internal fun MihonContentType.toKotatsuContentType(): ContentType = when (this) {
	MihonContentType.MANGA -> ContentType.MANGA
	MihonContentType.MANHWA -> ContentType.MANHWA
	MihonContentType.MANHUA -> ContentType.MANHUA
	MihonContentType.HENTAI_MANGA,
	MihonContentType.HENTAI_NOVEL,
	MihonContentType.HENTAI_VIDEO,
		-> ContentType.HENTAI

	MihonContentType.COMICS -> ContentType.COMICS
	MihonContentType.NOVEL -> ContentType.NOVEL
	MihonContentType.ONE_SHOT -> ContentType.ONE_SHOT
	MihonContentType.DOUJINSHI -> ContentType.DOUJINSHI
	MihonContentType.IMAGE_SET -> ContentType.IMAGE_SET
	MihonContentType.ARTIST_CG -> ContentType.ARTIST_CG
	MihonContentType.GAME_CG -> ContentType.GAME_CG
	MihonContentType.VIDEO,
	MihonContentType.OTHER,
		-> ContentType.OTHER
}
