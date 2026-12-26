package com.united.digitaldispatch.Apiservice.network

import com.united.digitaldispatch.Dispatch.models.CompleteDispatchRequest
import com.united.digitaldispatch.Dispatch.models.CompleteDispatchResponse
import com.united.digitaldispatch.Dispatch.models.CreateDispatchHeaderRequest
import com.united.digitaldispatch.Dispatch.models.CreateDispatchHeaderResponse
import com.united.digitaldispatch.Dispatch.models.DispatchHeaderListResponse
import com.united.digitaldispatch.Dispatch.models.DispatchUploadRequest
import com.united.digitaldispatch.Dispatch.models.DispatchUploadResponse
import com.united.digitaldispatch.Login.models.ItemMasterResponse
import com.united.digitaldispatch.Login.models.MasterDataResponse
import com.united.digitaldispatch.PSWReceipt.models.PSWReceiptCompleteRequest
import com.united.digitaldispatch.PSWReceipt.models.PSWReceiptCompleteResponse
import com.united.digitaldispatch.Login.models.StockResponse
import com.united.digitaldispatch.Dispatch.models.DeleteShipmentRequest
import com.united.digitaldispatch.Dispatch.models.DeleteShipmentResponse
import com.united.digitaldispatch.Login.models.TruckMasterResponse
import com.united.digitaldispatch.PSWDispatch.models.CreatePSWDispatchHeaderRequest
import com.united.digitaldispatch.PSWDispatch.models.PSWDispatchHeaderListResponse
import com.united.digitaldispatch.PSWDispatch.models.CreatePSWDispatchHeaderResponse
import com.united.digitaldispatch.Receipt.models.ReceiptBaleListResponse
import com.united.digitaldispatch.Receipt.models.ReceiptHeaderListResponse
import com.united.digitaldispatch.Receipt.models.ReceiptUploadRequest
import com.united.digitaldispatch.Receipt.models.ReceiptUploadResponse
import com.united.digitaldispatch.PSWReceipt.models.PswReceiptHeaderListResponse
import com.united.digitaldispatch.PSWReceipt.models.PswReceiptBaleListResponse
import com.united.digitaldispatch.PSWReceipt.models.PswReceiptUploadRequest
import com.united.digitaldispatch.PSWReceipt.models.PswReceiptUploadResponse
import com.united.digitaldispatch.Receipt.models.ReceiptCompleteRequest
import com.united.digitaldispatch.Receipt.models.ReceiptCompleteResponse
import com.united.digitaldispatch.Dispatch.models.CheckBaleStockAvailabilityRequest
import com.united.digitaldispatch.Dispatch.models.CheckBaleStockAvailabilityResponse
import com.united.digitaldispatch.Dispatch.models.DeleteDispatchBaleResponse
import com.united.digitaldispatch.GTDispatch.models.GtdDetailsUploadRequest
import com.united.digitaldispatch.GTDispatch.models.GtdDetailsUploadResponse
import com.united.digitaldispatch.GTDispatch.models.GtdHeaderListResponse
import com.united.digitaldispatch.GTDispatch.models.GtdInsertRequest
import com.united.digitaldispatch.GTDispatch.models.CompleteGTGradeTransferRequest
import com.united.digitaldispatch.GTDispatch.models.CompleteGTGradeTransferResponse
import com.united.digitaldispatch.GTDispatch.models.CompleteGtdDispatchRequest
import com.united.digitaldispatch.GTDispatch.models.CompleteGtdDispatchResponse
import com.united.digitaldispatch.GTDispatch.models.GtdInsertResponse
import okhttp3.ResponseBody


import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.POST
import retrofit2.http.Query

interface ApiService {

    @GET("Master/master-data")
    suspend fun getMasterData(): Response<MasterDataResponse>

    @GET("Master/items")
    suspend fun getItems(
        @Query("pageNumber") pageNumber: Int,
        @Query("pageSize") pageSize: Int
    ): Response<ItemMasterResponse>

    @GET("Master/stock")
    suspend fun getStock(
        @Query("orgnType") orgnType: String,
        @Query("orgnCode") orgnCode: String,
        @Query("pageNumber") pageNumber: Int,
        @Query("pageSize") pageSize: Int
    ): Response<StockResponse>


    @GET("Master/truck-master")
    suspend fun getTruckMaster(
        @Query("fromOrgn") fromOrgn: String
    ): Response<TruckMasterResponse>


    ////////////////////////////////Masters Over ----Dispatch Starts Here-----/////////////////////////

    @POST("Dispatch/create-dispatch-header")
    suspend fun createDispatchHeader(
        @Body request: CreateDispatchHeaderRequest
    ): Response<CreateDispatchHeaderResponse>

    @GET("Dispatch/GetDispatch-headers")
    suspend fun getDispatchHeaders(
        @Query("orgnCode") orgnCode: String
    ): Response<DispatchHeaderListResponse>

  /*  // TODO: replace with the real delete-shipment endpoint / method / body
    @POST("Dispatch/delete-dispatch-header")
    suspend fun deleteDispatchHeader(
        @Body request: DeleteDispatchHeaderRequest
    ): Response<ApiMessageResponse>*/

    @POST("Dispatch/Insert_DispatchBales")
    suspend fun uploadDispatchBales(
        @Body request: DispatchUploadRequest
    ): Response<DispatchUploadResponse>

    // Check live bale availability before Dispatch entry
    @POST("Master/check-bale-stock-availability")
    suspend fun checkBaleStockAvailability(
        @Body request: CheckBaleStockAvailabilityRequest
    ): Response<CheckBaleStockAvailabilityResponse>

    /** return sync - full url is passed in (see DISPATCH_CHANGES_URL in the repository) */
    @GET("Dispatch/sync-dispatch-changes")
    suspend fun getDispatchChanges(
        @Query("shipmentNo") shipmentNo: String,
        @Query("fromChangeId") fromChangeId: Long
    ): Response<ResponseBody>

    // ApiService
    @POST("Dispatch/complete-dispatch")
    suspend fun completeDispatch(
        @Body request: CompleteDispatchRequest
    ): Response<CompleteDispatchResponse>


    @DELETE("PSW_Dispatch/delete-dispatch-bale")
    suspend fun deleteDispatchBale(
        @Query("gpilBaleNumber") gpilBaleNumber: String,
        @Query("shipmentNo") shipmentNo: String,
        @Query("senderOrgnCode") senderOrgnCode: String
    ): Response<DeleteDispatchBaleResponse>

   ////////////////////////////////Dispatch Over ----PSW Dispatch Starts Here-----/////////////////////////




    // PSW DISPATCH - vikram
    @POST("PSW_Dispatch/create-PSW-dispatch-header")
    suspend fun createPswDispatchHeader(
        @Body request: CreatePSWDispatchHeaderRequest
    ): Response<CreatePSWDispatchHeaderResponse>

    @GET("PSW_Dispatch/PSW-dispatch-headers")
    suspend fun getPswDispatchHeaders(
        @Query("orgnCode") orgnCode: String
    ): Response<PSWDispatchHeaderListResponse>

    // PSW upload (same request / response as Dispatch)
    @POST("PSW_Dispatch/Insert_PSW_DispatchBales")
    suspend fun uploadPswDispatchBales(
        @Body request: DispatchUploadRequest
    ): Response<DispatchUploadResponse>

    // PSW return sync
    @GET("PSW_Dispatch/sync-PSW_dispatch-changes")
    suspend fun getPswDispatchChanges(
        @Query("shipmentNo") shipmentNo: String,
        @Query("fromChangeId") fromChangeId: Long
    ): Response<ResponseBody>

    @POST("PSW_Dispatch/complete-PSW-dispatch")
    suspend fun completePswDispatch(
        @Body request: CompleteDispatchRequest
    ): Response<CompleteDispatchResponse>

    ////////////////////////////////PSW Dispatch Over ----Receipt Starts Here-----/////////////////////////

    @GET("Receipt/receipt-headers")
    suspend fun getReceiptHeaders(
        @Query("recOrgnCode") recOrgnCode: String
    ): Response<ReceiptHeaderListResponse>

    @GET("Receipt/receipt-bales")
    suspend fun getReceiptBales(
        @Query("shipmentNo") shipmentNo: String      // Retrofit encodes 2025/P27/... to %2F for you
    ): Response<ReceiptBaleListResponse>

    @POST("Receipt/Insert_ReceiptBales")
    suspend fun uploadReceiptBales(
        @Body request: ReceiptUploadRequest
    ): Response<ReceiptUploadResponse>

    @GET("Receipt/sync-receipt-changes")
    suspend fun getReceiptChanges(
        @Query("shipmentNo") shipmentNo: String,
        @Query("fromChangeId") fromChangeId: Long
    ): Response<ResponseBody>

    @POST("Receipt/complete-receipt")
    suspend fun completeReceipt(
        @Body request: ReceiptCompleteRequest
    ): Response<ReceiptCompleteResponse>

//////////////////////////////// Receipt Over ---- PSW Receipt Starts Here /////////////////////////

    // PSW RECEIPT - HEADER LIST
    @GET("PSW_Receipt/PSW_Receipt-headers")
    suspend fun getPswReceiptHeaders(
        @Query("recOrgnCode") recOrgnCode: String
    ): Response<PswReceiptHeaderListResponse>

    @GET("PSW_Receipt/PSW_Receipt-bales")
    suspend fun getPswReceiptBales(
        @Query("shipmentNo") shipmentNo: String
    ): Response<PswReceiptBaleListResponse>

    @POST("PSW_Receipt/Insert_PSW_ReceiptBales")
    suspend fun uploadPswReceiptBales(
        @Body request: PswReceiptUploadRequest
    ): Response<PswReceiptUploadResponse>

    @GET("PSW_Receipt/sync-PSW_receipt-changes")
    suspend fun getPswReceiptChanges(
        @Query("shipmentNo") shipmentNo: String,
        @Query("fromChangeId") fromChangeId: Long
    ): Response<ResponseBody>

    @POST("PSW_Receipt/complete-PSW-receipt")
    suspend fun completePSWReceipt(
        @Body request: PSWReceiptCompleteRequest
    ): Response<PSWReceiptCompleteResponse>

    @DELETE("PSW_Dispatch/delete-shipment")
    suspend fun deleteShipment(
        @Query("shipmentNo") shipmentNo: String
    ): Response<DeleteShipmentResponse>




    ////////////////////////////////GTD Starts Here/////////////////////////

    @POST("GTD/insert-gtd-hdr")
    suspend fun insertGtdHeader(
        @Body request: GtdInsertRequest
    ): Response<GtdInsertResponse>

    // TODO: confirm the real path and query name of the list API
    @GET("GTD/gtd-hdrs-list")
    suspend fun getGtdHeaders(
        @Query("orgnCode") orgnCode: String
    ): Response<GtdHeaderListResponse>

    @POST("GTD/insert-gtd-details")
    suspend fun insertGtdDetails(
        @Body request: GtdDetailsUploadRequest
    ): Response<GtdDetailsUploadResponse>

    @GET("GTD/sync-gtd-changes")
    suspend fun getGtdChanges(
        @Query("shipmentNo") shipmentNo: String,
        @Query("fromChangeId") fromChangeId: Long
    ): Response<ResponseBody>

    @POST("GTD/complete-gtd-grade-transfer")
    suspend fun completeGTGradeTransfer(
        @Body request: CompleteGTGradeTransferRequest
    ): Response<CompleteGTGradeTransferResponse>

    @POST("GTD/complete-gtd-dispatch")
    suspend fun completeGtdDispatch(
        @Body request: CompleteGtdDispatchRequest
    ): Response<CompleteGtdDispatchResponse>

}