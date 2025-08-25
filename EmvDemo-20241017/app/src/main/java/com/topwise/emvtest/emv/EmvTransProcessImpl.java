

package com.topwise.emvtest.emv;
/****
 *   EmvTransProcessImpl is the emv callback interface
 *   each callback needs to be executed synchronously,If asynchronous processing is required,
 *      Please add a lock,in this demo we use ConditionVariable to keep callback block
 *      the emv callback follow blew steps:
 *
 *       APP                                        Emv Kernel
 *
 *     -------------- if card have multi-application ------
 *       |-----------onReqAppAidSelect---------------- |
 *     ------------ if card have multi-application -------
 *
 *       |-----------onUpToAppKernelType------------- |
 *       |-----------onReqFinalAidSelect------------- |
 *       |-----------onConfirmCardInfo---------------  |
 *       |-----------onReqGetPinProc----------------  |
 *       |-----------onReqOnlineProc------------------  |
 */

import android.content.Context;
import android.content.DialogInterface;
import android.os.ConditionVariable;
import android.os.Handler;
import android.os.Message;
import android.os.RemoteException;
import android.text.TextUtils;
import android.util.Log;

import androidx.appcompat.app.AlertDialog;

import com.topwise.cloudpos.aidl.emv.level2.Combination;
import com.topwise.cloudpos.aidl.emv.level2.EmvCapk;
import com.topwise.cloudpos.aidl.pinpad.AidlPinpad;
import com.topwise.cloudpos.aidl.pinpad.GetPinListener;
import com.topwise.cloudpos.aidl.pinpad.PinParam;
import com.topwise.cloudpos.data.PinpadConstant;
import com.topwise.cloudpos.struct.BytesUtil;
import com.topwise.emvtest.App;
import com.topwise.emvtest.MainActivity;
import com.topwise.emvtest.device.ConfiUtils;
import com.topwise.emvtest.entity.TransData;
import com.topwise.emvtest.entity.TransResult;
import com.topwise.emvtest.param.AidParam;
import com.topwise.emvtest.param.AppCombinationHelper;
import com.topwise.emvtest.param.CapkParam;
import com.topwise.emvtest.transmit.Online;
import com.topwise.manager.AppLog;
import com.topwise.manager.TopUsdkManage;
import com.topwise.manager.emv.api.IEmv;
import com.topwise.manager.emv.entity.EinputType;
import com.topwise.manager.emv.entity.EmvAidParam;
import com.topwise.manager.emv.entity.EmvOnlineResp;
import com.topwise.manager.emv.entity.EmvPinEnter;
import com.topwise.manager.emv.enums.ECVMStatus;
import com.topwise.manager.emv.enums.EKernelType;
import com.topwise.manager.emv.enums.EOnlineResult;
import com.topwise.manager.emv.enums.EPinType;
import com.topwise.manager.emv.impl.ETransProcessListenerImpl;
import com.topwise.toptool.api.convert.IConvert;
import com.topwise.toptool.impl.TopTool;

import java.util.List;

/**
 * Creation date：2021/6/23 on 16:30
 * Describe:
 * Author:wangweicheng
 */
public class EmvTransProcessImpl extends ETransProcessListenerImpl {
    private static final String TAG = EmvTransProcessImpl.class.getSimpleName();
    public static final int SHOW = 0x99;

    private AidlPinpad mPinpad = App.usdkManage.getPinpad(0);

    private Context context;
    private TransData transData;
    private ConditionVariable cv;

    private int intResult;
    private IEmv emv;
    private Handler handler;
    private IConvert convert = TopTool.getInstance().getConvert();


    public EmvTransProcessImpl(Context context, TransData transData, IEmv emv,Handler handler) {
        this.context = context;
        this.transData = transData;
        this.emv = emv;
        this.handler = handler;
    }

    /**
     * Multiple Aid options
     * if the card has multiple application ,this callback will be called .
     * in this callback ,the application list should show to custom,the custom should
     * choose one application ,and emv process will continue
     * @param aids the aid list
     * @return  int  the return value is the chosen aid  index
     */
    @Override
    public int onReqAppAidSelect(final String[] aids) {
        AppLog.d(TAG, "requestAidSelect = ");
        cv = new ConditionVariable();
        handler.post(new Runnable() {
            @Override
            public void run() {
                AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.mContxt);
                builder.setTitle("Please Choose Application ");
                builder.setSingleChoiceItems(aids, intResult, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        intResult = which;
                    }
                });
                builder.setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        cv.open();

                    }
                });
                AlertDialog dialog = builder.create();
                dialog.setCancelable(false);
                dialog.show();
            }
        });
        if (cv != null) {
            cv.block();
        }
        AppLog.d(TAG, "intResult = " + intResult);
        return intResult;
    }

    /**
     * kernel type
     * EMV 0x00
     *KERNTYPE_MC = 0x02;
     *KERNTYPE_VISA = 0x03;
     *KERNTYPE_AMEX = 0x04;
     *KERNTYPE_JCB = 0x05;
     *KERNTYPE_ZIP = 0x06; //Discover ZIP or 16
     *KERNTYPE_DPAS = 0x06;//Discover DPAS
     *KERNTYPE_QPBOC = 0x07;
     *KERNTYPE_RUPAY = 0x0D;
     *KERNTYPE_PURE = 0x12;
     * @param kernelType
     */
    @Override
    public void onUpToAppKernelType(EKernelType kernelType) {
        transData.setKernelType(kernelType.getKernelID());
    }

    /**
     *final aid select ,this callback is before gpo ,If
     * there are any parameters that need to be changed,
     * you can set the TLV here
     * @return
     */
    @Override
    public boolean onReqFinalAidSelect() {
        AppLog.d(TAG,"finalAidSelect = ");
        byte[] aucAid;
        String aid = null;
        byte[] aucRandom;
        String random = null;
        aucAid = emv.getTlv(0x4F);
        aucRandom = emv.getTlv(0x9f37);
        if (aucAid != null) {
            aid = BytesUtil.bytes2HexString(aucAid);
            random = BytesUtil.bytes2HexString(aucRandom);
            transData.setAid(aid);
            transData.setRandom(random);
            Log.d(TAG, "aid: " + aid);
        } else {
            return false;
        }
        return true;

    }

    /**
     * confirm Card no
     * @param cardNo
     * @return boolean  true: check card successfully emv process continue
     *                  fail: check card fail,the emv process will stop
     */
    @Override
    public boolean onConfirmCardInfo(String cardNo) {
        transData.setPan(cardNo);
        sendMessage("Pan "+cardNo);
        /********* the RF usually no need check card ,directly return true  **********/
        if (transData.getEnterMode() == EinputType.CTL) {
            return true;
        }

        /********* TODO: for the IC card ,Displays the card number confirmation screen and then returns true or false depending on your choice.*/

        return true;
    }

    private void sendMessage(String tip){
        Message message = Message.obtain();
        message.what = SHOW;
        message.obj = tip;
        handler.sendMessage(message);
    }

    /**
     * request input PinBlock, this callback should
     * @param pinType
     *          ONLINE_PIN_REQ :online pin mode
     *          OFFLINE_PLAIN_TEXT_PIN_REQ:offline pin mode
     *          PCI_MODE_REQ:PCI pin mode
     * @param pinTryCount  just use for offline pin to  indicates the remain time  of inputting  pins
     * @return EmvPinEnter
     * ecvmStatus :
     *          ENTER_OK:input pin successfully
     *          ENTER_BYPASS: bypass
     *          ENTER_CANCEL: user cancel
     *          ENTER_TIME_OUT: time out
     * PlainTextPin: the offline pin Plain Text ,it just use for offline pin
     */
    @Override
    public EmvPinEnter onReqGetPinProc(final  EPinType pinType, int pinTryCount) {
        sendMessage("Please Input Pin");
        EmvPinEnter emvPinEnter = new EmvPinEnter();
        cv = new ConditionVariable();
        try {
            mPinpad.setPinKeyboardMode(1);
            PinParam pinParam = new PinParam(
                    ConfiUtils.pinIndex,
                    pinType.getType(),
                    transData.getPan(),
                    PinpadConstant.KeyType.KEYTYPE_PEK,
                    "0,4,5,6,7,8,9,10,11,12");
            mPinpad.getPin(pinParam.getParam(), new GetPinListener.Stub() {
                @Override
                public void onInputKey(int len, String msg) throws RemoteException {
                    Log.i(TAG, " onInputKey");
                    sendMessage(msg +" Len:"+len);
                }

                @Override
                public void onError(int errorCode) throws RemoteException {
                    Log.i(TAG, " onError " + errorCode);
                    sendMessage("Pin Error :"+errorCode);
                    emvPinEnter.setEcvmStatus(ECVMStatus.ENTER_CANCEL);
                    cv.open();
                }

                @Override
                public void onConfirmInput(byte[] pin) throws RemoteException {
                    if (pin == null || pin.length == 0){
                        sendMessage("Pin Bypass");
                        emvPinEnter.setEcvmStatus(ECVMStatus.ENTER_BYPASS);
                        transData.setHasPin(false);
                    }else {
                        String pinblock =convert.bcdToStr(pin);
                        Log.i(TAG, " onConfirmInput " + pinblock);
                        sendMessage("PinBlock  :"+pinblock);
                        emvPinEnter.setEcvmStatus(ECVMStatus.ENTER_OK);
                        if (pinType == EPinType.ONLINE_PIN_REQ) {
                            transData.setHasPin(true);
                            transData.setPinblock(pinblock);
                        } else {
                            transData.setHasPin(false);
                            emvPinEnter.setPlainTextPin(pinblock);
                        }
                    }
                    cv.open();
                }

                @Override
                public void onCancelKeyPress() throws RemoteException {
                    Log.i(TAG, " onCancelKeyPress ");
                    sendMessage("Pin Cancel");
                    emvPinEnter.setEcvmStatus(ECVMStatus.ENTER_CANCEL);
                    cv.open();
                }

                @Override
                public void onStopGetPin() throws RemoteException {
                    Log.i(TAG, " onStopGetPin ");
                }

                @Override
                public void onTimeout() throws RemoteException {
                    Log.i(TAG, "get  onTimeout  ");
                }
            });

        } catch (RemoteException e) {
            // TODO Auto-generated catch block
            e.printStackTrace();
        }
        cv.block();
        return emvPinEnter;
    }

    /**
     * IC Request Online
     * @return EmvOnlineResp
     */
    @Override
    public EmvOnlineResp onReqOnlineProc() {
        //
        Log.i(TAG, "onRequestOnline =========== ");
        EmvOnlineResp emvEntity = new EmvOnlineResp();

        /****** 1.save the card info ,tvr ,tsi and filed 55 *********/
        saveCardInfoAndCardSeq();
        saveTvrTsi();
        getFiled55();

        /****** 2.online *********/
        int onlineRet =  Online.getInstance().transMit(transData);
        AppLog.e("ActionEmvProcess","onlineRet  " + onlineRet);

        /****** 3.set the online result back to emv kernel *********/
        if (onlineRet == TransResult.SUCC){
            if ("00".equals(transData.getResponseCode())){
                emvEntity.seteOnlineResult(EOnlineResult.ONLINE_APPROVE);
                String rspF55 = transData.getRecvIccData();
                emvEntity.parseFiled55(rspF55);
                emvEntity.setAuthRespCode(transData.getResponseCode().getBytes());
                emvEntity.setExistAuthRespCode(true);
            }else{ //Online  reject
                emvEntity.seteOnlineResult(EOnlineResult.ONLINE_REFER);
            }
        }else {
            emvEntity.seteOnlineResult(EOnlineResult.ONLINE_FAILED);
        }
        return emvEntity;
    }
    @Override
    public List<Combination> onLoadCombinationParam() {
        AppLog.d(TAG," onLoadCombinationParam =========");
        return AppCombinationHelper.getInstance().getAppCombinationList();
    }
    @Override
    public EmvAidParam onFindCurAidParamProc(String sAid) {
        AppLog.d(TAG," onFindCurAidParamProc =========" +sAid );
        return AidParam.getCurrentAidParam(sAid);
    }

    @Override
    public EmvCapk onFindIssCapkParamProc(String sRid, byte bCapkIndex) {
        AppLog.d(TAG," onFindIssCapkParamProc =========" +sRid +" bCapkIndex = "+ BytesUtil.byte2HexString(bCapkIndex));
        return CapkParam.getEmvCapkParam(sRid,bCapkIndex);
    }

    private void saveCardInfoAndCardSeq() {
        byte[] track2 = emv.getTlv(0x57);
        String strTrack2 = convert.bcdToStr(track2);
        strTrack2 = strTrack2.split("F")[0];
        transData.setTrack2(strTrack2);
        AppLog.d(TAG," saveCardInfoAndCardSeq  strTrack2 =" + strTrack2);
        // pan
        String pan = getPan(strTrack2);
        transData.setPan(pan);
        AppLog.d(TAG," saveCardInfoAndCardSeq  pan =" + pan);
        // expire data
        byte[] expDate = emv.getTlv(0x5f24);
        if (expDate != null && expDate.length > 0) {
            String temp = convert.bcdToStr(expDate);
            transData.setExpDate(temp.substring(0, 4));
            AppLog.d(TAG," saveCardInfoAndCardSeq  expDate =" + temp);
        }
        // card serial number
        byte[] cardSeq = emv.getTlv(0x5f34);
        if (cardSeq != null && cardSeq.length > 0) {
            String temp = convert.bcdToStr(cardSeq);
            transData.setCardSerialNo(temp.substring(0, 2));
            AppLog.d(TAG," saveCardInfoAndCardSeq  cardSeq =" + temp);
        }
    }


    /**
     AID	    M	Tag 84
     App Name	M	Tag 9F12
     TC     	M	Tag 9F26 (2GAC)
     TVR	    M	Tag 95 (2GAC)
     TSI	    M	Tag 9B (2GAC)
     Card Holder Name	M	Tag 5F20
     */
    private void saveTvrTsi() {
        IEmv emv = TopUsdkManage.getInstance().getEmvHelper();
        String temp = "";
        try {
            byte[] valueTVR = emv.getTlv(0x95);
            if (valueTVR != null && valueTVR.length > 0) {
                temp = convert.bcdToStr(valueTVR);
                if (!TextUtils.isEmpty(temp)) transData.setTvr(temp);
                AppLog.emvd("EmvResultUtlis setTVR(): " + temp);
            }
            byte[] valueATC = emv.getTlv(0x9F36);
            if (valueATC != null && valueATC.length > 0) {
                temp = convert.bcdToStr(valueATC);
                if (!TextUtils.isEmpty(temp)) transData.setAtc(temp);
                AppLog.emvd("EmvResultUtlis setATC(): " + temp);
            }
            //0x9B
            byte[] valueTis  = emv.getTlv(0x9B);
            if (valueTis != null && valueTis.length > 0) {
                temp = convert.bcdToStr(valueTis);
                if (!TextUtils.isEmpty(temp)) transData.setTsi(temp);
                AppLog.emvd("EmvResultUtlis setTsi(): " + temp);
            }
            //0x9F26
            byte[] valueTc  = emv.getTlv(0x9F26);
            if (valueTc != null && valueTc.length > 0) {
                temp = convert.bcdToStr(valueTc);
                if (!TextUtils.isEmpty(temp)) transData.setTc(temp);
                AppLog.emvd("EmvResultUtlis setTc(): " + temp);
            }
            //0x9F12
            byte[] valueAppname  = emv.getTlv(0x9F12);
            if (valueAppname != null && valueAppname.length > 0) {
                temp = new String(valueAppname);
                if (!TextUtils.isEmpty(temp)) transData.setEmvAppName(temp);
                AppLog.emvd("EmvResultUtlis setEmvAppName(): " + temp);
            }
            //0x84
            byte[] valueAid  = emv.getTlv(0x84);
            if (valueAid != null && valueAid.length > 0) {
                temp = convert.bcdToStr(valueAid);
                if (!TextUtils.isEmpty(temp)) transData.setAid(temp);
                AppLog.emvd("EmvResultUtlis setAid(): " + temp);
            }
            byte[] valuehname  = emv.getTlv(0x5F20);
            if (valuehname != null && valuehname.length > 0) {
//                AppLog.emvd("EmvResultUtlis Card Holder Name(): " + convert.bcdToStr(valuehname));
                temp = new String(valuehname);
                if (!TextUtils.isEmpty(temp)) transData.setCardHolderName(temp);
                AppLog.emvd("EmvResultUtlis Card Holder Name(): " + temp);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private  void getFiled55(){
        byte[] f55 = EmvTags.getF55(emv);
        if (f55 != null && f55.length > 0) {
            transData.setSendIccData(convert.bcdToStr(f55));
        }

    }
    public  String getPan(String track) {
        if (track == null)
            return null;

        int len = track.indexOf('=');
        if (len < 0) {
            len = track.indexOf('D');
            if (len < 0)
                return null;
        }

        if ((len < 10) || (len > 19))
            return null;

        return track.substring(0, len);
    }

}
