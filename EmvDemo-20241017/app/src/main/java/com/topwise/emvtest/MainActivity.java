package com.topwise.emvtest;
/**************
 * Emv Demo Test Step
 * 1,Click button INIT KEY  run  method onInitKey, inject a test key
 * 2,Click button INIT AID AND CAPK , run method onInitCAPK,inject the capk and aid
 * 3,Click button STAR ,run method checkCard , begin start search card , if the IC or RF
 * card detect ,gotoEmv will be called  to go into emv process,
 *
 */

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Message;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.topwise.cloudpos.aidl.emv.level2.EmvKernelConfig;
import com.topwise.cloudpos.aidl.emv.level2.EmvTerminalInfo;
import com.topwise.emvtest.device.ConfiUtils;
import com.topwise.emvtest.device.Device;
import com.topwise.emvtest.emv.EmvResultUtlis;
import com.topwise.emvtest.emv.EmvTags;
import com.topwise.emvtest.emv.EmvTransProcessImpl;
import com.topwise.emvtest.entity.TransData;
import com.topwise.emvtest.param.AidParam;
import com.topwise.emvtest.param.AppCombinationHelper;
import com.topwise.emvtest.param.CapkParam;
import com.topwise.emvtest.param.SysParam;
import com.topwise.manager.AppLog;
import com.topwise.manager.card.api.ICardReader;
import com.topwise.manager.card.entity.CardData;
import com.topwise.manager.card.impl.CardReader;
import com.topwise.manager.emv.api.IEmv;
import com.topwise.manager.emv.entity.EinputType;
import com.topwise.manager.emv.entity.EmvOutCome;
import com.topwise.manager.emv.entity.EmvTransPraram;
import com.topwise.manager.emv.enums.ETransStatus;
import com.topwise.manager.emv.impl.TransProcess;
import com.topwise.toptool.api.convert.IConvert;
import com.topwise.toptool.impl.TopTool;

import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;


public class MainActivity extends Activity {
    protected static final String TAG = MainActivity.class.getSimpleName();
    private TextView textViewShow;
    private  ScrollView scrollView;
    private StringBuffer stringBuffer;
    public static Context mContxt;
    private int SEARCH_CARD_TIME = 60000;
    public static final int SHOW = 0x99;
    private   ICardReader cardReader;
    private TransData transData;
    private IConvert convert = TopTool.getInstance().getConvert();
    private IEmv  emv;
    private int keyType  =0 ;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mContxt = this;
        setContentView(R.layout.activity_main);
        textViewShow = (TextView)findViewById(R.id.tv_show);
        scrollView = (ScrollView)findViewById(R.id.scrollView);
        onInitCAPK(null);
    }


    public void start(View view) {
        clear();
        transInit();
        inputAmount();
    }

    public void ClearLog(View view) {
        clear();
    }
    private void clear(){
        keyType = 0;
        stringBuffer = null;
        textViewShow.setText("");
    }

    private void sendShow(String text){
        Message m = new Message();
        m.what = SHOW;
        m.obj = text;
        myHandler.sendMessage(m);
    }

    private void saveMessage(String text){
        if (stringBuffer == null) {
            stringBuffer = new StringBuffer();
        }
        stringBuffer.append(text).append("\n");
        textViewShow.setText(stringBuffer.toString());
        scrollView.fullScroll(View.FOCUS_DOWN);
    }

    private MyHandler myHandler = new MyHandler(this);

    class MyHandler extends Handler {
        WeakReference weakReference;

        public MyHandler(Activity activity) {
            weakReference = new WeakReference(activity);
        }
        @Override
        public void handleMessage(Message msg) {
            switch (msg.what){
                case SHOW:
                    String show = (String)msg.obj;
                    saveMessage(show);
                    break;
                default:
                    break;
            }
        }
    }

    private void checkCard(){
        sendShow("Please INSERT / TAP CARD");
        TransProcess.getInstance().preInit(AppCombinationHelper.getInstance().getAppCombinationList());
        cardReader = CardReader.getInstance();
        /**
         * @param isMag
         * @param isIcc
         * @param isRf
         * @param outtime Unit second
         * @param onReadCardListener
         */
        cardReader.startFindCard(false, true, true, SEARCH_CARD_TIME / 1000, new CardReader.onReadCardListener() {
                    @Override
                    public void getReadState(CardData cardData) {
                        AppLog.d(TAG,"cardData" +cardData.toString());
                        if (cardData!= null && CardData.EReturnType.OK == cardData.geteReturnType()) {
                            switch (cardData.geteCardType()) {
                                case IC:
                                    sendShow("IC CARD");
                                    AppLog.d("jeremy"," ===========  find IC  card =============" );
                                    transData.setEnterMode(EinputType.CT);
                                    gotoEmv();
                                    break;
                                case RF:
                                    transData.setEnterMode(EinputType.CTL);
                                    sendShow("RF CARD");
                                    AppLog.d("jeremy"," ===========  find RF card =============" );
                                    gotoEmv();
                                    break;
                                case MAG:
                                    sendShow("MAG CARD");
                                    /***********TODO: magnetic  card go to input pin ,online etc process  ****/
                                    break;
                                default:
                                    break;
                            }
                        } else {
                            cardReader.cancel();
                            sendShow("Search card fail");
                        }
                    }

            @Override
            public void onNotification(CardData.EReturnType eReturnType) {

            }

        });

    }

    private void inputAmount() {
        LayoutInflater inflater = getLayoutInflater();
        View dialogView = inflater.inflate(R.layout.dialog_edit, null);
        EditText editText = dialogView.findViewById(R.id.edit_text_dialog);
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Input Amount Unit In Cent");
        builder.setView(dialogView);
        builder.setPositiveButton("OK", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                String input = editText.getText().toString();
                if(TextUtils.isEmpty(input)||Integer.parseInt(input)== 0) {
                    Toast.makeText(mContxt, "Please Input Correctly Amount", Toast.LENGTH_SHORT).show();
                    return;
                }
                transData.setAmount(input);
                checkCard();
            }
        });
        builder.setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
            }
        });

        // 显示对话框
        AlertDialog dialog = builder.create();
        dialog.show();
    }


    private void gotoEmv(){
        {

            /**********1，init Emv Terminal data ************/
            EmvTerminalInfo emvTerminalInfo = EmvResultUtlis.setEmvTerminalInfo();
            EinputType einputType = transData.getEnterMode();
            if (einputType == EinputType.CT) {
                emvTerminalInfo.setUcTerminalEntryMode((byte) 0x05);
            } else {
                emvTerminalInfo.setUcTerminalEntryMode((byte) 0x07);
            }

            /**********2，init Emv transaction params ************/
            EmvTransPraram emvTransPraram = new EmvTransPraram(EmvTags.checkKernelTransType(transData));
            Calendar calender = Calendar.getInstance();
            String year = String.format("%04d", calender.get(Calendar.YEAR));
            emvTransPraram.setAucTransDate(year.substring(2) + transData.getDate());
            emvTransPraram.setAucTransTime(transData.getTime());
            emvTransPraram.setTransNo(transData.getTransNo());
            String amount = transData.getAmount();
            if (TextUtils.isEmpty(amount)){
                amount = "0";
            }
            String amountOther = transData.getCashAmount();
            if (TextUtils.isEmpty(amountOther)){
                amountOther = "0";
            }
            emvTransPraram.setAmount(Long.parseLong(amount));
            emvTransPraram.setAmountOther(Long.parseLong(amountOther));
            String transCurCode = SysParam.COUNTRY_CODE;
            emvTransPraram.setAucTransCurCode(transCurCode);

            /**********3，init Emv kernel config  ************/
            EmvKernelConfig emvKernelConfig = EmvResultUtlis.setEmvKernelConfig();

            emv = App.usdkManage.getEmvHelper();
            emv.init(einputType);
            emv.setProcessListener(new EmvTransProcessImpl(this,transData, emv,myHandler));
            emv.setTerminalInfo(emvTerminalInfo);
            emv.setTransPraram(emvTransPraram);
            emv.setKernelConfig(emvKernelConfig);

            /**********4，start Emv process  ************/
            EmvOutCome emvOutCome = emv.StartEmvProcess();

            /**********5，handle Emv result  ************/
            if (ETransStatus.ONLINE_APPROVE == emvOutCome.geteTransStatus() ||
                    ETransStatus.OFFLINE_APPROVE == emvOutCome.geteTransStatus()) {
                sendShow("Emv Process Success");
            } else if (ETransStatus.ONLINE_REQUEST == emvOutCome.geteTransStatus()) { //eg rufund
                sendShow("Emv Process Success");
            } else {
                sendShow("Emv Process fail");
            }
            cardReader.cancel();
        }
    }
    public void onInitCAPK(View view){
        // get aid capk list
         CapkParam capkParam = new CapkParam();
         capkParam.init(this);
         capkParam.saveAll();
         AidParam aidParam = new AidParam();
         aidParam.init(this);
         aidParam.saveAll();
         if(view != null) {
             sendShow("Init CAPK AID Success");
         }
    }

    /**
     * transInit
     *
     * @return TransData
     */
    public  TransData transInit() {

        transData = new TransData();
        transData.setMerchID("123456789012345");
        transData.setTermID("12345678");
        transData.setTransNo(123456);
        transData.setBatchNo(1);
        transData.setDate(getDate().substring(4));
        transData.setTime(getTime());
        transData.setDatetime(getDatetime());

        return transData;
    }



    private String getDatetime() {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss");
        Date date = new Date(System.currentTimeMillis());
        return dateFormat.format(date);
    }

    @SuppressLint("SimpleDateFormat")
    public static String getDate() {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyyMMdd");
        Date date = new Date(System.currentTimeMillis());
        return dateFormat.format(date);
    }
    /**
     * 获取时间HHMMSS
     *
     * @return
     */
    @SuppressLint("SimpleDateFormat")
    public static String getTime() {
        SimpleDateFormat dateFormat = new SimpleDateFormat("HHmmss");
        Date date = new Date(System.currentTimeMillis());
        return dateFormat.format(date);
    }
    public void onInitKey(View view) {
        clear();
        String[] keyTypeList = new String[]{"M/S","DUKPT"};
        AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.mContxt);
        builder.setTitle("Please Choose Key Type");
        builder.setSingleChoiceItems(keyTypeList, keyType, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                keyType = which;
            }
        });
        builder.setPositiveButton("OK", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                loadKeys(keyType);
            }
        });
        builder.setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
            }
        });
        AlertDialog dialog = builder.create();
        dialog.show();
    }

    private void loadKeys(int type ){
        boolean b = false;
        if(type == 0){
            b = Device.injectMain(ConfiUtils.mMainkey, convert.strToBcd(ConfiUtils.Mainkey, IConvert.EPaddingPosition.PADDING_RIGHT));
            Log.d("TAG","injectMain ======" +b );
            sendShow("inject Master key " + b);
            b = Device.injectPIK(ConfiUtils.KEYTYPE_PEK, ConfiUtils.mMainkey, ConfiUtils.pinIndex, convert.strToBcd(ConfiUtils.Pinkey, IConvert.EPaddingPosition.PADDING_RIGHT));
            Log.d("TAG","injectPIK ======" +b );
            sendShow("inject PIK key " + b);
        }else{
            b = Device.writeBdkPin(ConfiUtils.pinIndex, convert.strToBcd(ConfiUtils.pinBdk, IConvert.EPaddingPosition.PADDING_RIGHT),
            convert.strToBcd(ConfiUtils.INITKSN, IConvert.EPaddingPosition.PADDING_RIGHT));
            sendShow("writeBdkPin key " + b);
        }
    }
    @Override
    public void onDestroy() {
        super.onDestroy();
        Device.enableHomeAndRecent(false);
    }
}

