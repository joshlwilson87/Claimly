package au.org.claimly.app

import android.content.Context
import au.org.claimly.documents.AndroidDocumentEngine
import au.org.claimly.documents.MlKitRecognizer

/** Retain for application lifetime; close only after all document operations finish. */
class DocumentRuntime(context: Context, services: RuntimeServices): AutoCloseable {
    private val recognizer = MlKitRecognizer()
    val engine = AndroidDocumentEngine(services.storage,
        java.io.File(context.applicationContext.cacheDir, "claimly-document-scratch"), recognizer)
    override fun close() = recognizer.close()
}
