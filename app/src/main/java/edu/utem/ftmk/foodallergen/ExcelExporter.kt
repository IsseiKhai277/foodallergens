package edu.utem.ftmk.foodallergen

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.util.Log
import org.apache.poi.ss.usermodel.*
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

/**
 * BITP 3453 Mobile Application Development
 *
 * @author Emaliana Kasmuri, FTMK, UTeM
 *
 * Purpose:
 * Export prediction results to Excel file for submission
 * Each model's results are saved in separate tabs
 * Includes all three metric categories as per project requirements
 */
object ExcelExporter {

    /**
     * Export prediction results to a user-selected URI location
     * 
     * @param context Application context
     * @param uri The URI of the file to write to (from SAF file picker)
     * @param foodDataByModel Map of model name to list of food data
     * @return Result with success or error
     */
    fun exportToUri(
        context: Context,
        uri: Uri,
        foodDataByModel: Map<String, List<FoodData>>
    ): Result<Unit> {
        return try {
            val workbook = XSSFWorkbook()
            
            // Create a sheet for each model
            foodDataByModel.forEach { (modelName, foodList) ->
                createModelSheet(workbook, modelName, foodList)
            }
            
            // Create summary sheet
            createSummarySheet(workbook, foodDataByModel)
            
            // Write to user-selected location via ContentResolver
            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                workbook.write(outputStream)
            } ?: throw Exception("Cannot open output stream for selected location")
            
            workbook.close()
            
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("ExcelExporter", "Error exporting to Uri", e)
            Result.failure(e)
        }
    }

    /**
     * Export prediction results to a specific file (for sharing)
     * 
     * @param context Application context
     * @param file The file to write to
     * @param foodDataByModel Map of model name to list of food data
     * @return Result with success or error
     */
    fun exportToFile(
        context: Context,
        file: File,
        foodDataByModel: Map<String, List<FoodData>>
    ): Result<Unit> {
        return try {
            val workbook = XSSFWorkbook()
            
            // Create a sheet for each model
            foodDataByModel.forEach { (modelName, foodList) ->
                createModelSheet(workbook, modelName, foodList)
            }
            
            // Create summary sheet
            createSummarySheet(workbook, foodDataByModel)
            
            // Write to file
            FileOutputStream(file).use { outputStream ->
                workbook.write(outputStream)
            }
            
            workbook.close()
            
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("ExcelExporter", "Error exporting to file", e)
            Result.failure(e)
        }
    }

    /**
     * Export prediction results to Excel file (legacy method - saves to Documents folder)
     * 
     * @param context Application context
     * @param foodDataByModel Map of model name to list of food data
     * @return Result with file path or error
     */
    fun exportToExcel(
        context: Context,
        foodDataByModel: Map<String, List<FoodData>>
    ): Result<String> {
        return try {
            val workbook = XSSFWorkbook()
            
            // Create a sheet for each model
            foodDataByModel.forEach { (modelName, foodList) ->
                createModelSheet(workbook, modelName, foodList)
            }
            
            // Create summary sheet
            createSummarySheet(workbook, foodDataByModel)
            
            // Save file
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "FoodAllergen_Predictions_$timestamp.xlsx"
            val documentsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            val file = File(documentsDir, fileName)
            
            FileOutputStream(file).use { outputStream ->
                workbook.write(outputStream)
            }
            
            workbook.close()
            
            Result.success(file.absolutePath)
        } catch (e: Exception) {
            Log.e("ExcelExporter", "Error exporting to Excel", e)
            Result.failure(e)
        }
    }
    
    /**
     * Create a sheet for a specific model's predictions
     */
    private fun createModelSheet(workbook: XSSFWorkbook, modelName: String, foodList: List<FoodData>) {
        val sheetName = modelName.substringBefore("-Q").substringBefore(".gguf").take(31) // Excel limit
        val sheet = workbook.createSheet(sheetName)
        
        // Header styles
        val headerStyle = workbook.createCellStyle().apply {
            fillForegroundColor = IndexedColors.GREY_25_PERCENT.index
            fillPattern = FillPatternType.SOLID_FOREGROUND
            alignment = HorizontalAlignment.CENTER
            val font = workbook.createFont()
            font.bold = true
            setFont(font)
        }
        
        // Create header row - Following project requirements for prediction records
        val headerRow = sheet.createRow(0)
        val headers = listOf(
            // Basic Info
            "ID",
            "Food Name",
            "Input Ingredients",
            "Ground Truth Allergens",
            "Predicted Allergens",
            "Dataset",
            
            // Prediction Quality Metrics (Table 2)
            "TP",
            "FP",
            "FN",
            "TN",
            "Precision",
            "Recall",
            "F1 Micro",
            "Exact Match",
            "Hamming Loss",
            "FNR",
            
            // Safety-Oriented Metrics (Table 3)
            "Hallucination Rate (%)",
            "Over-prediction Rate (%)",
            "Abstention Accuracy (%)",
            
            // On-Device Efficiency Metrics (Table 4)
            "Latency (ms)",
            "TTFT (ms)",
            "ITPS",
            "OTPS",
            "OET (ms)",
            "Java Heap (KB)",
            "Native Heap (KB)",
            "Total PSS (KB)"
        )
        
        headers.forEachIndexed { index, header ->
            headerRow.createCell(index).apply {
                setCellValue(header)
                cellStyle = headerStyle
            }
        }
        
        // Data rows - Essential prediction records per project requirements
        foodList.forEachIndexed { rowIndex, food ->
            val row = sheet.createRow(rowIndex + 1)
            var colIndex = 0
            
            // Basic Info
            row.createCell(colIndex++).setCellValue(food.id)
            row.createCell(colIndex++).setCellValue(food.name)
            row.createCell(colIndex++).setCellValue(food.ingredients)
            row.createCell(colIndex++).setCellValue(food.allergensMapped)
            row.createCell(colIndex++).setCellValue(food.predictedAllergens)
            row.createCell(colIndex++).setCellValue(food.datasetNumber.toDouble())
            
            // Prediction Quality Metrics (Table 2) - Calculate from confusion matrix
            food.qualityMetrics?.let { qm ->
                val tp = qm.truePositives
                val fp = qm.falsePositives
                val fn = qm.falseNegatives
                val tn = qm.trueNegatives
                
                // Calculate metrics from confusion matrix
                val precision = if (tp + fp > 0) tp.toDouble() / (tp + fp) else 0.0
                val recall = if (tp + fn > 0) tp.toDouble() / (tp + fn) else 0.0
                val microF1 = if (2 * tp + fp + fn > 0) (2.0 * tp) / (2.0 * tp + fp + fn) else 0.0
                val hammingLoss = (fp + fn).toDouble() / 9.0 // 9 allergens total
                val fnr = if (tp + fn > 0) fn.toDouble() / (tp + fn) else 0.0
                
                row.createCell(colIndex++).setCellValue(tp.toDouble())
                row.createCell(colIndex++).setCellValue(fp.toDouble())
                row.createCell(colIndex++).setCellValue(fn.toDouble())
                row.createCell(colIndex++).setCellValue(tn.toDouble())
                row.createCell(colIndex++).setCellValue(precision)
                row.createCell(colIndex++).setCellValue(recall)
                row.createCell(colIndex++).setCellValue(microF1)
                row.createCell(colIndex++).setCellValue(if (qm.isExactMatch) "YES" else "NO")
                row.createCell(colIndex++).setCellValue(hammingLoss)
                row.createCell(colIndex++).setCellValue(fnr)
            } ?: run {
                colIndex += 10 // Skip quality metrics if not available
            }
            
            // Safety-Oriented Metrics (Table 3) - Calculate from ground truth vs prediction
            val safetyMetrics = calculateSafetyMetrics(food.ingredients, food.allergensMapped, food.predictedAllergens)
            
            row.createCell(colIndex++).setCellValue(safetyMetrics.hallucinationRate)
            row.createCell(colIndex++).setCellValue(safetyMetrics.overPredictionRate)
            row.createCell(colIndex++).setCellValue(safetyMetrics.abstentionAccuracy)
            
            // On-Device Efficiency Metrics (Table 4)
            food.metrics?.let { m ->
                row.createCell(colIndex++).setCellValue(m.latencyMs.toDouble())
                row.createCell(colIndex++).setCellValue(m.ttft.toDouble())
                row.createCell(colIndex++).setCellValue(m.itps.toDouble())
                row.createCell(colIndex++).setCellValue(m.otps.toDouble())
                row.createCell(colIndex++).setCellValue(m.oet.toDouble())
                row.createCell(colIndex++).setCellValue(m.javaHeapKb.toDouble())
                row.createCell(colIndex++).setCellValue(m.nativeHeapKb.toDouble())
                row.createCell(colIndex++).setCellValue(m.totalPssKb.toDouble())
            } ?: run {
                colIndex += 8 // Skip efficiency metrics if not available
            }
        }
        
        // Note: autoSizeColumn() uses java.awt.font.FontRenderContext which is not available on Android
        // Columns will use default width. Users can manually adjust in Excel if needed.
    }
    
    /**
     * Create summary sheet with aggregated metrics
     */
    private fun createSummarySheet(workbook: XSSFWorkbook, foodDataByModel: Map<String, List<FoodData>>) {
        val sheet = workbook.createSheet("Summary")
        
        val headerStyle = workbook.createCellStyle().apply {
            fillForegroundColor = IndexedColors.LIGHT_BLUE.index
            fillPattern = FillPatternType.SOLID_FOREGROUND
            val font = workbook.createFont()
            font.bold = true
            font.color = IndexedColors.WHITE.index
            setFont(font)
        }
        
        val sectionStyle = workbook.createCellStyle().apply {
            fillForegroundColor = IndexedColors.GREY_25_PERCENT.index
            fillPattern = FillPatternType.SOLID_FOREGROUND
            val font = workbook.createFont()
            font.bold = true
            setFont(font)
        }
        
        var rowIndex = 0
        
        // Title
        val titleRow = sheet.createRow(rowIndex++)
        titleRow.createCell(0).apply {
            setCellValue("Food Allergen Prediction - Comprehensive Metrics Summary")
            cellStyle = headerStyle
        }
        
        rowIndex++ // Empty row
        
        // Create header row for metrics table
        val metricsHeaderRow = sheet.createRow(rowIndex++)
        val metricsHeaders = listOf(
            "Model", "Samples", 
            "Precision", "Recall", "F1 Micro", "EMR (%)", "Hamming Loss", "FNR",
            "Hallucination Rate (%)", "Over-prediction Rate (%)", "Abstention Accuracy (%)",
            "Avg Latency (ms)", "Avg TTFT (ms)", "Avg ITPS", "Avg OTPS", "Avg Memory (KB)"
        )
        metricsHeaders.forEachIndexed { index, header ->
            metricsHeaderRow.createCell(index).apply {
                setCellValue(header)
                cellStyle = sectionStyle
            }
        }
        
        // Calculate and populate metrics for each model
        foodDataByModel.forEach { (modelName, foodList) ->
            val row = sheet.createRow(rowIndex++)
            var colIndex = 0
            
            // Model name (short version)
            row.createCell(colIndex++).setCellValue(modelName.substringBefore("-Q").substringBefore(".gguf"))
            
            // Sample count
            val n = foodList.size
            row.createCell(colIndex++).setCellValue(n.toDouble())
            
            // Calculate aggregated quality metrics from confusion matrix
            var totalTP = 0
            var totalFP = 0
            var totalFN = 0
            var totalTN = 0
            var exactMatches = 0
            
            var hallucinationCount = 0
            var overPredictionCount = 0
            var abstentionCases = 0
            var correctAbstentionCount = 0
            
            var sumLatency = 0L
            var sumTTFT = 0L
            var sumITPS = 0L
            var sumOTPS = 0L
            var sumMemory = 0L
            var countWithMetrics = 0
            
            foodList.forEach { food ->
                food.qualityMetrics?.let { qm ->
                    totalTP += qm.truePositives
                    totalFP += qm.falsePositives
                    totalFN += qm.falseNegatives
                    totalTN += qm.trueNegatives
                    if (qm.isExactMatch) exactMatches++
                }
                
                // Calculate safety metrics on-the-fly
                val safetyMetrics = calculateSafetyMetrics(food.ingredients, food.allergensMapped, food.predictedAllergens)
                if (safetyMetrics.hallucinationRate > 0) hallucinationCount++
                if (safetyMetrics.overPredictionRate > 0) overPredictionCount++
                if (safetyMetrics.abstentionAccuracy >= 0) {
                    abstentionCases++
                    if (safetyMetrics.abstentionAccuracy == 100.0) correctAbstentionCount++
                }
                
                food.metrics?.let { m ->
                    sumLatency += m.latencyMs
                    sumTTFT += m.ttft
                    sumITPS += m.itps
                    sumOTPS += m.otps
                    sumMemory += m.totalPssKb
                    countWithMetrics++
                }
            }
            
            // Calculate aggregated metrics from confusion matrix totals
            val precision = if (totalTP + totalFP > 0) totalTP.toDouble() / (totalTP + totalFP) else 0.0
            val recall = if (totalTP + totalFN > 0) totalTP.toDouble() / (totalTP + totalFN) else 0.0
            val microF1 = if (2 * totalTP + totalFP + totalFN > 0) {
                (2.0 * totalTP) / (2.0 * totalTP + totalFP + totalFN)
            } else 0.0
            val emr = if (n > 0) (exactMatches.toDouble() / n) * 100 else 0.0
            val hammingLoss = if (n > 0) (totalFP + totalFN).toDouble() / (n * 9) else 0.0
            val fnr = if (totalTP + totalFN > 0) totalFN.toDouble() / (totalTP + totalFN) else 0.0
            
            // Prediction Quality Metrics
            row.createCell(colIndex++).setCellValue(precision)
            row.createCell(colIndex++).setCellValue(recall)
            row.createCell(colIndex++).setCellValue(microF1)
            row.createCell(colIndex++).setCellValue(emr)
            row.createCell(colIndex++).setCellValue(hammingLoss)
            row.createCell(colIndex++).setCellValue(fnr)
            
            // Safety-Oriented Metrics (rates)
            row.createCell(colIndex++).setCellValue(if (n > 0) (hallucinationCount.toDouble() / n) * 100 else 0.0)
            row.createCell(colIndex++).setCellValue(if (n > 0) (overPredictionCount.toDouble() / n) * 100 else 0.0)
            row.createCell(colIndex++).setCellValue(
                if (abstentionCases > 0) (correctAbstentionCount.toDouble() / abstentionCases) * 100 else 100.0
            )
            
            // On-Device Efficiency Metrics
            row.createCell(colIndex++).setCellValue(if (countWithMetrics > 0) sumLatency.toDouble() / countWithMetrics else 0.0)
            row.createCell(colIndex++).setCellValue(if (countWithMetrics > 0) sumTTFT.toDouble() / countWithMetrics else 0.0)
            row.createCell(colIndex++).setCellValue(if (countWithMetrics > 0) sumITPS.toDouble() / countWithMetrics else 0.0)
            row.createCell(colIndex++).setCellValue(if (countWithMetrics > 0) sumOTPS.toDouble() / countWithMetrics else 0.0)
            row.createCell(colIndex++).setCellValue(if (countWithMetrics > 0) sumMemory.toDouble() / countWithMetrics else 0.0)
        }
        
        // Set manual column widths (autoSizeColumn uses AWT which is not available on Android)
        for (i in 0 until 16) {
            sheet.setColumnWidth(i, 4000) // ~20 characters
        }
        sheet.setColumnWidth(0, 6000) // Model name wider
    }
    
    /**
     * Data class for safety metrics calculation results
     */
    private data class SafetyMetricsResult(
        val hallucinationRate: Double,
        val overPredictionRate: Double,
        val abstentionAccuracy: Double
    )
    
    /**
     * Helper function to calculate all safety-oriented metrics
     */
    private fun calculateSafetyMetrics(ingredients: String, groundTruth: String, predicted: String): SafetyMetricsResult {
        val actualSet = normalizeAllergenString(groundTruth)
        val predictedSet = normalizeAllergenString(predicted)
        
        // Hallucination Rate: Has hallucinated allergens (not in truth AND not in ingredients)
        val hasHallucination = predictedSet.any { allergen ->
            allergen !in actualSet && !isAllergenInIngredients(allergen, ingredients)
        }
        val hallucinationRate = if (hasHallucination) 100.0 else 0.0
        
        // Over-prediction Rate: Has extra allergens beyond ground truth
        val hasOverPrediction = (predictedSet - actualSet).isNotEmpty()
        val overPredictionRate = if (hasOverPrediction) 100.0 else 0.0
        
        // Abstention Accuracy: Correctly predicted empty when ground truth is empty
        val abstentionAccuracy = if (actualSet.isEmpty()) {
            if (predictedSet.isEmpty()) 100.0 else 0.0
        } else {
            -1.0 // N/A when ground truth is not empty
        }
        
        return SafetyMetricsResult(
            hallucinationRate = hallucinationRate,
            overPredictionRate = overPredictionRate,
            abstentionAccuracy = abstentionAccuracy
        )
    }
    
    /**
     * Helper function to normalize allergen string
     */
    private fun normalizeAllergenString(allergens: String): Set<String> {
        if (allergens.isBlank() || allergens.equals("EMPTY", ignoreCase = true)) {
            return emptySet()
        }
        return allergens.lowercase()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "empty" && it != "none" }
            .toSet()
    }
    
    /**
     * Helper function to check if allergen is in ingredients
     */
    private fun isAllergenInIngredients(allergen: String, ingredients: String): Boolean {
        val allergenKeywords = mapOf(
            "milk" to listOf("milk", "dairy", "cheese", "butter", "cream", "whey", "casein", "lactose"),
            "eggs" to listOf("egg", "eggs", "albumin", "mayonnaise"),
            "fish" to listOf("fish", "tuna", "salmon", "cod", "anchov"),
            "shellfish" to listOf("shellfish", "shrimp", "crab", "lobster", "prawn", "oyster", "clam", "mussel"),
            "tree nuts" to listOf("almond", "cashew", "walnut", "pecan", "pistachio", "hazelnut", "macadamia", "nut"),
            "peanuts" to listOf("peanut", "groundnut"),
            "wheat" to listOf("wheat", "flour", "gluten", "bread", "pasta"),
            "soybeans" to listOf("soy", "soybean", "tofu", "edamame"),
            "sesame" to listOf("sesame", "tahini")
        )
        
        val keywords = allergenKeywords[allergen.lowercase()] ?: return false
        val ingredientsLower = ingredients.lowercase()
        return keywords.any { ingredientsLower.contains(it) }
    }
}
