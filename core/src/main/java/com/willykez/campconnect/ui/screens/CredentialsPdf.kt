package com.willykez.campconnect.ui.screens

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import com.willykez.campconnect.data.reports.CredentialEntry
import com.willykez.campconnect.data.reports.PdfReport
import com.willykez.campconnect.data.reports.ReportBuilder
import com.willykez.campconnect.data.reports.ReportFiles
import com.willykez.campconnect.data.reports.ReportStyle
import com.willykez.campconnect.ui.theme.Brand
import com.willykez.campconnect.viewmodel.CampusViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Makes the printable "starting passwords" PDF for the people who were just added. */
internal fun makeCredentialsPdf(
  context: Context, viewModel: CampusViewModel, campus: String, roleLabel: String, programme: String?, entries: List<CredentialEntry>
): File {
  val sw = viewModel.t("en", "sw") == "sw"
  val style = ReportStyle(
    accent = Brand.palette.accentLight.toArgb(), deep = Brand.palette.deep.toArgb(), campus = campus,
    t = { en, s -> if (sw) s else en }
  )
  val spec = ReportBuilder.credentials(entries, style, roleLabel, programme)
  val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
  val file = ReportFiles.file(context, "starting-passwords-$stamp")
  PdfReport.render(spec, file)
  return file
}
