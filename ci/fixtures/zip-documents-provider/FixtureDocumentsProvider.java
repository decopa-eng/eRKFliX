package dev.decopa.erkvision.fixture;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.io.FileOutputStream;

/** Disposable CI fixture. No personal files, network or general filesystem access. */
public final class FixtureDocumentsProvider extends DocumentsProvider {
    static final String AUTHORITY="dev.decopa.erkvision.fixture.documents";
    static final String DOC="fixture.zip", SLOW="slow.zip", ROOT="synthetic";
    static final String TEXT="1\n00:00:01,000 --> 00:00:02,000\nİkinci bölüm.\n";
    static final String[] ROOT_COLUMNS={Root.COLUMN_ROOT_ID,Root.COLUMN_DOCUMENT_ID,Root.COLUMN_TITLE,Root.COLUMN_FLAGS,Root.COLUMN_MIME_TYPES};
    static final String[] DOC_COLUMNS={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS,Document.COLUMN_SIZE};
    @Override public boolean onCreate(){return true;}
    @Override public Cursor queryRoots(String[] projection){
        MatrixCursor result=new MatrixCursor(projection==null?ROOT_COLUMNS:projection);
        MatrixCursor.RowBuilder row=result.newRow();
        for(String name:result.getColumnNames()){
            Object value=null;
            if(Root.COLUMN_ROOT_ID.equals(name)||Root.COLUMN_DOCUMENT_ID.equals(name))value=ROOT;
            else if(Root.COLUMN_TITLE.equals(name))value="Synthetic ZIP CI";
            else if(Root.COLUMN_FLAGS.equals(name))value=Root.FLAG_LOCAL_ONLY;
            else if(Root.COLUMN_MIME_TYPES.equals(name))value="application/zip";
            row.add(value);
        }
        return result;
    }
    private void row(MatrixCursor result,String id)throws FileNotFoundException{
        if(!ROOT.equals(id)&&!DOC.equals(id)&&!SLOW.equals(id))throw new FileNotFoundException("Synthetic document only");
        MatrixCursor.RowBuilder row=result.newRow();
        for(String name:result.getColumnNames()){
            Object value=null;
            if(Document.COLUMN_DOCUMENT_ID.equals(name))value=id;
            else if(Document.COLUMN_DISPLAY_NAME.equals(name))value=ROOT.equals(id)?"Synthetic ZIP CI":id;
            else if(Document.COLUMN_MIME_TYPE.equals(name))value=ROOT.equals(id)?Document.MIME_TYPE_DIR:"application/zip";
            else if(Document.COLUMN_FLAGS.equals(name))value=0;
            else if(Document.COLUMN_SIZE.equals(name)&&(DOC.equals(id)||SLOW.equals(id)))value=fixture().length();
            row.add(value);
        }
    }
    @Override public Cursor queryDocument(String id,String[] projection)throws FileNotFoundException{
        MatrixCursor result=new MatrixCursor(projection==null?DOC_COLUMNS:projection);
        row(result,id);return result;
    }
    @Override public Cursor queryChildDocuments(String parent,String[] projection,String sort)throws FileNotFoundException{
        if(!ROOT.equals(parent))throw new FileNotFoundException("Synthetic root only");
        MatrixCursor result=new MatrixCursor(projection==null?DOC_COLUMNS:projection);
        row(result,DOC);row(result,SLOW);return result;
    }
    @Override public boolean isChildDocument(String parent,String child){
        return ROOT.equals(parent)&&(DOC.equals(child)||SLOW.equals(child));
    }
    private synchronized File fixture()throws FileNotFoundException{
        File file=new File(getContext().getCacheDir(),DOC);
        if(file.isFile())return file;
        try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(file))){
            out.putNextEntry(new ZipEntry("episode2.srt"));
            out.write(TEXT.getBytes(StandardCharsets.UTF_8));out.closeEntry();
        }catch(IOException e){file.delete();throw new FileNotFoundException("Synthetic fixture unavailable");}
        return file;
    }
    @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal)throws FileNotFoundException{
        if((!DOC.equals(id)&&!SLOW.equals(id))||!"r".equals(mode))throw new FileNotFoundException("Read-only synthetic document");
        if(SLOW.equals(id)){
            // Deliberately uncooperative but bounded independent provider.
            // Test fixture only; no production provider behavior is changed.
            android.util.Log.i("ErkZipFixture","SLOW_OPEN_STARTED");
            android.os.SystemClock.sleep(12000L);
            android.util.Log.i("ErkZipFixture","SLOW_OPEN_FINISHED");
        }else if(signal!=null)signal.throwIfCanceled();
        return ParcelFileDescriptor.open(fixture(),ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
